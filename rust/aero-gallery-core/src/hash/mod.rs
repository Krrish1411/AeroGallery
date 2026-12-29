//! Hashing (SHA-256), perceptual dHash, and 256-bin RGB + Luminance histogram computation.

pub mod duplicates;

use sha2::{Digest, Sha256};

#[derive(Debug, Clone, uniffi::Record)]
pub struct HistogramBins {
    pub red: Vec<u32>,
    pub green: Vec<u32>,
    pub blue: Vec<u32>,
    pub luminance: Vec<u32>,
}

/// Computes lowercase hex SHA-256 checksum for any byte buffer.
#[uniffi::export]
pub fn sha256_hex(bytes: Vec<u8>) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    hex::encode(hasher.finalize())
}

/// Computes 256-bin RGB + Rec.601 luminance histogram from packed RGBA pixels.
#[uniffi::export]
pub fn compute_rgb_histogram(rgba: Vec<u8>) -> HistogramBins {
    let mut red = vec![0u32; 256];
    let mut green = vec![0u32; 256];
    let mut blue = vec![0u32; 256];
    let mut luminance = vec![0u32; 256];

    for px in rgba.as_chunks::<4>().0 {
        let r = px[0] as usize;
        let g = px[1] as usize;
        let b = px[2] as usize;
        let luma = ((r * 77 + g * 150 + b * 29) >> 8).min(255);
        red[r] += 1;
        green[g] += 1;
        blue[b] += 1;
        luminance[luma] += 1;
    }

    HistogramBins {
        red,
        green,
        blue,
        luminance,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sha256_matches_known_vector() {
        let digest = sha256_hex(b"hello".to_vec());
        assert_eq!(
            digest,
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
        );
    }

    #[test]
    fn computes_rgb_and_luma_histogram() {
        let rgba = vec![
            255, 0, 0, 255, // pure red
            0, 255, 0, 255, // pure green
            0, 0, 255, 255, // pure blue
            255, 255, 255, 255, // white
        ];
        let bins = compute_rgb_histogram(rgba);
        assert_eq!(bins.red[255], 2);
        assert_eq!(bins.red[0], 2);
        assert_eq!(bins.green[255], 2);
        assert_eq!(bins.blue[255], 2);
        assert_eq!(bins.luminance[255], 1);
    }

    #[test]
    fn handles_empty_histogram_buffer() {
        let bins = compute_rgb_histogram(Vec::new());
        assert_eq!(bins.red.len(), 256);
        assert_eq!(bins.red.iter().sum::<u32>(), 0);
    }
}
