#version 300 es
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform sampler2D uCurveLut;     // 256x1 RGB/Luma Tone Curve texture
uniform sampler2D uLut3DStrip;   // 256x16 packed 16x16x16 3D LUT strip
uniform int uHasLut3D;
uniform float uLutIntensity;

uniform float uExposure;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uWhites;
uniform float uBlacks;
uniform float uClarity;
uniform float uDehaze;
uniform float uVibrance;
uniform float uSaturation;
uniform float uTemperature;
uniform float uTint;
uniform float uVignette;
uniform float uGrain;
uniform float uSplitBalance;
uniform float uSplitAmount;
uniform vec3 uSplitShadowColor;
uniform vec3 uSplitHighlightColor;

vec3 samplePackedLut(vec3 c) {
    float blueIdx = clamp(c.b, 0.0, 1.0) * 15.0;
    float slice0 = floor(blueIdx);
    float slice1 = min(15.0, slice0 + 1.0);
    float f = fract(blueIdx);

    vec2 uv0 = vec2((slice0 * 16.0 + c.r * 15.0 + 0.5) / 256.0, (c.g * 15.0 + 0.5) / 16.0);
    vec2 uv1 = vec2((slice1 * 16.0 + c.r * 15.0 + 0.5) / 256.0, (c.g * 15.0 + 0.5) / 16.0);
    return mix(texture(uLut3DStrip, uv0).rgb, texture(uLut3DStrip, uv1).rgb, f);
}

void main() {
    vec4 src = texture(uTexture, vTexCoord);
    vec3 c = src.rgb;

    // Exposure & Dehaze
    c *= pow(2.0, uExposure);
    c = mix(c, (c - 0.5) * 1.18 + 0.5, uDehaze * 0.5);

    // Temperature & Tint
    c.r += uTemperature * 0.14;
    c.b -= uTemperature * 0.14;
    c.g += uTint * 0.10;

    // Highlights / Shadows / Whites / Blacks
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    float shadowMask = smoothstep(0.6, 0.0, luma);
    float highlightMask = smoothstep(0.4, 1.0, luma);
    c += uShadows * shadowMask * 0.25;
    c += uHighlights * highlightMask * 0.25;
    c += uWhites * smoothstep(0.75, 1.0, luma) * 0.18;
    c += uBlacks * smoothstep(0.25, 0.0, luma) * 0.18;

    // Contrast & Clarity approximation
    c = (c - 0.5) * (1.0 + uContrast * 0.65) + 0.5;
    c = (c - 0.5) * (1.0 + uClarity * 0.25) + 0.5;

    // Tone curve LUT
    c = clamp(c, 0.0, 1.0);
    c.r = texture(uCurveLut, vec2(c.r, 0.5)).r;
    c.g = texture(uCurveLut, vec2(c.g, 0.5)).g;
    c.b = texture(uCurveLut, vec2(c.b, 0.5)).b;

    // Vibrance & Saturation
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float sat = maxC - minC;
    float gray = dot(c, vec3(0.299, 0.587, 0.114));
    float vibScale = 1.0 + uVibrance * (1.0 - sat) * 0.8;
    c = mix(vec3(gray), c, max(0.0, vibScale * (1.0 + uSaturation)));

    // Split Toning
    if (uSplitAmount > 0.001) {
        float bal = clamp(gray + uSplitBalance * 0.35, 0.0, 1.0);
        vec3 tone = mix(uSplitShadowColor, uSplitHighlightColor, bal);
        c = mix(c, tone, uSplitAmount * 0.22);
    }

    // Optional 3D LUT strip
    if (uHasLut3D == 1 && uLutIntensity > 0.001) {
        vec3 lutColor = samplePackedLut(clamp(c, 0.0, 1.0));
        c = mix(c, lutColor, uLutIntensity);
    }

    // Vignette
    vec2 centered = vTexCoord - 0.5;
    float dist = dot(centered, centered) * 2.0;
    c *= 1.0 - clamp(dist * uVignette, 0.0, 0.85);

    // Subtle film grain
    if (uGrain > 0.001) {
        float noise = fract(sin(dot(vTexCoord, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
        c += noise * uGrain * 0.12;
    }

    fragColor = vec4(clamp(c, 0.0, 1.0), src.a);
}
