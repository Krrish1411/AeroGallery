//! Duplicate finder: SHA-256 exact duplicates + 64-bit perceptual dHash (Hamming <= 5).

#[uniffi::export]
pub fn dhash_hamming_distance(a: u64, b: u64) -> u32 {
    (a ^ b).count_ones()
}

/// Computes a 64-bit difference hash (dHash) from a 9x8 grayscale sample slice (72 bytes).
#[uniffi::export]
pub fn compute_dhash_9x8(gray_9x8: Vec<u8>) -> u64 {
    if gray_9x8.len() != 72 {
        return u64::MAX;
    }
    let mut hash = 0u64;
    let mut bit = 0u32;
    for row in 0..8 {
        let row_start = row * 9;
        for col in 0..8 {
            let left = gray_9x8[row_start + col];
            let right = gray_9x8[row_start + col + 1];
            if left > right {
                hash |= 1u64 << bit;
            }
            bit += 1;
        }
    }
    hash
}

#[uniffi::export]
pub fn are_near_duplicates(a: u64, b: u64, max_hamming: u32) -> bool {
    dhash_hamming_distance(a, b) <= max_hamming
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_dhash_and_hamming_distance() {
        let mut ramp = vec![0u8; 72];
        for (i, byte) in ramp.iter_mut().enumerate() {
            *byte = (i % 9) as u8 * 20;
        }
        let h1 = compute_dhash_9x8(ramp.clone());
        ramp[0] = 255;
        let h2 = compute_dhash_9x8(ramp);
        assert!(are_near_duplicates(h1, h2, 5));
        assert_eq!(dhash_hamming_distance(h1, h1), 0);
    }
}
