//! JPEG XL (.jxl) inspection, decode, and lossless savings helpers.

use std::io::Cursor;

use jxl_oxide::JxlImage;
use thiserror::Error;

#[derive(Debug, Error, uniffi::Error)]
pub enum JxlError {
    #[error("Empty JXL input buffer")]
    EmptyInput,
    #[error("Failed to decode JXL image: {detail}")]
    DecodeFailed { detail: String },
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct DecodedImage {
    pub width: u32,
    pub height: u32,
    pub rgba: Vec<u8>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct JxlSavingsSummary {
    pub original_bytes: u64,
    pub jxl_bytes: u64,
    pub saved_bytes: i64,
    pub saved_percent: f32,
}

/// Checks whether bytes start with a JPEG XL codestream or ISOBMFF container signature.
#[uniffi::export]
pub fn is_jxl_signature(bytes: Vec<u8>) -> bool {
    if bytes.len() >= 2 && bytes[0] == 0xFF && bytes[1] == 0x0A {
        return true;
    }
    bytes.len() >= 12 && bytes[0..4] == [0x00, 0x00, 0x00, 0x0C] && &bytes[4..8] == b"JXL "
}

/// Calculates lossless space savings comparing original JPG bytes against JXL bytes.
#[uniffi::export]
pub fn calculate_jxl_savings(original_bytes: u64, jxl_bytes: u64) -> JxlSavingsSummary {
    let saved_bytes = original_bytes as i64 - jxl_bytes as i64;
    let saved_percent = if original_bytes == 0 {
        0.0
    } else {
        (saved_bytes as f64 / original_bytes as f64 * 100.0) as f32
    };
    JxlSavingsSummary {
        original_bytes,
        jxl_bytes,
        saved_bytes,
        saved_percent,
    }
}

/// Decodes a JPEG XL byte buffer into packed 8-bit RGBA pixels.
#[uniffi::export]
pub fn decode_jxl_to_rgba(bytes: Vec<u8>) -> Result<DecodedImage, JxlError> {
    const MAX_JXL_PIXELS: u64 = 100_000_000;
    if bytes.is_empty() {
        return Err(JxlError::EmptyInput);
    }

    let image =
        JxlImage::builder()
            .read(Cursor::new(bytes))
            .map_err(|e| JxlError::DecodeFailed {
                detail: e.to_string(),
            })?;

    let frame = image.render_frame(0).map_err(|e| JxlError::DecodeFailed {
        detail: e.to_string(),
    })?;
    let stream = frame.image_all_channels();
    let width = stream.width() as u32;
    let height = stream.height() as u32;
    let channels = stream.channels();
    let samples = stream.buf();

    let pixels =
        (width as u64)
            .checked_mul(height as u64)
            .ok_or_else(|| JxlError::DecodeFailed {
                detail: "Image dimensions overflow".to_string(),
            })?;
    if width == 0 || height == 0 || pixels > MAX_JXL_PIXELS {
        return Err(JxlError::DecodeFailed {
            detail: "Image dimensions out of supported range".to_string(),
        });
    }
    let byte_len = (pixels as usize)
        .checked_mul(4)
        .ok_or_else(|| JxlError::DecodeFailed {
            detail: "Image buffer size overflow".to_string(),
        })?;
    let mut rgba = Vec::new();
    rgba.try_reserve_exact(byte_len)
        .map_err(|e| JxlError::DecodeFailed {
            detail: format!("Out of memory allocating RGBA buffer: {e}"),
        })?;
    for idx in 0..pixels as usize {
        let base = idx * channels;
        let r = to_u8(samples.get(base).copied().unwrap_or(0.0));
        let g = if channels >= 3 {
            to_u8(samples.get(base + 1).copied().unwrap_or(0.0))
        } else {
            r
        };
        let b = if channels >= 3 {
            to_u8(samples.get(base + 2).copied().unwrap_or(0.0))
        } else {
            r
        };
        let a = if channels >= 4 {
            to_u8(samples.get(base + 3).copied().unwrap_or(1.0))
        } else if channels == 2 {
            to_u8(samples.get(base + 1).copied().unwrap_or(1.0))
        } else {
            255
        };
        rgba.extend_from_slice(&[r, g, b, a]);
    }

    Ok(DecodedImage {
        width,
        height,
        rgba,
    })
}

fn to_u8(sample: f32) -> u8 {
    (sample.clamp(0.0, 1.0) * 255.0).round() as u8
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn detects_naked_jxl_signature() {
        assert!(is_jxl_signature(vec![0xFF, 0x0A, 0x00, 0x01]));
    }

    #[test]
    fn detects_container_jxl_signature() {
        let mut header = vec![0x00, 0x00, 0x00, 0x0C];
        header.extend_from_slice(b"JXL ");
        header.extend_from_slice(&[0x0D, 0x0A, 0x87, 0x0A]);
        assert!(is_jxl_signature(header));
    }

    #[test]
    fn rejects_jpeg_signature() {
        assert!(!is_jxl_signature(vec![0xFF, 0xD8, 0xFF, 0xE0]));
    }

    #[test]
    fn calculates_savings_accurately() {
        let summary = calculate_jxl_savings(1000, 780);
        assert_eq!(summary.saved_bytes, 220);
        assert!((summary.saved_percent - 22.0).abs() < 0.01);
    }

    #[test]
    fn guards_zero_original_bytes() {
        let summary = calculate_jxl_savings(0, 0);
        assert_eq!(summary.saved_percent, 0.0);
    }
}
