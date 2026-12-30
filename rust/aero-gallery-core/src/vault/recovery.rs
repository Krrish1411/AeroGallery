//! Generates 260-bit (>= 256-bit) cryptographically secure Offline Recovery Keys
//! formatted as 13 groups of 4 Crockford Base32 chars (no 0/O/1/I).

use rand_core::{OsRng, RngCore};

const ALPHABET: &[u8; 32] = b"23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const KEY_CHARS: usize = 52;
const GROUP_SIZE: usize = 4;

#[uniffi::export]
pub fn generate_recovery_key() -> String {
    let mut raw = [0u8; KEY_CHARS];
    OsRng.fill_bytes(&mut raw);
    let separators = (KEY_CHARS / GROUP_SIZE) - 1;
    let mut out = String::with_capacity(KEY_CHARS + separators);
    for (idx, byte) in raw.iter().enumerate() {
        if idx > 0 && idx % GROUP_SIZE == 0 {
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
    fn generates_thirteen_grouped_blocks_with_260_bit_entropy() {
        let key = generate_recovery_key();
        let groups: Vec<&str> = key.split('-').collect();
        assert_eq!(groups.len(), 13);
        assert!(groups.iter().all(|g| g.len() == 4));
        assert_eq!(normalize_recovery_key(key.clone()).len(), 52);
        assert!(!key.contains('0'));
        assert!(!key.contains('O'));
        assert!(!key.contains('1'));
        assert!(!key.contains('I'));
    }
}
