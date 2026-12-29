//! Generates 256-bit cryptographically secure Offline Recovery Keys
//! formatted as `XXXX-XXXX-XXXX-XXXX-XXXX-XXXX` (Crockford Base32, no 0/O/1/I).

use rand_core::{OsRng, RngCore};

const ALPHABET: &[u8; 32] = b"23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

#[uniffi::export]
pub fn generate_recovery_key() -> String {
    let mut raw = [0u8; 24];
    OsRng.fill_bytes(&mut raw);
    let mut out = String::with_capacity(29);
    for (idx, byte) in raw.iter().enumerate() {
        if idx > 0 && idx % 4 == 0 {
            out.push('-');
        }
        let ch = ALPHABET[(*byte as usize) % ALPHABET.len()] as char;
        out.push(ch);
    }
    out
}

#[uniffi::export]
pub fn normalize_recovery_key(input: String) -> String {
    input
        .trim()
        .to_uppercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn generates_six_grouped_blocks() {
        let key = generate_recovery_key();
        assert_eq!(key.len(), 29);
        assert_eq!(key.split('-').count(), 6);
        assert!(!key.contains('0'));
        assert!(!key.contains('O'));
        assert!(!key.contains('1'));
        assert!(!key.contains('I'));
    }
}
