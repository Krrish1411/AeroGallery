//! XChaCha20-Poly1305 chunked AEAD encryption & decryption for Aero Vault.
//! Each chunk uses sub-nonce `base_nonce XOR LE64(chunk_index)` and AAD `file_uuid || chunk_index`.

use chacha20poly1305::{
    aead::{Aead, KeyInit, Payload},
    XChaCha20Poly1305, XNonce,
};
use rand_core::{OsRng, RngCore};
use thiserror::Error;
use zeroize::Zeroize;

pub const STANDARD_CHUNK_SIZE: usize = 256 * 1024;
pub const VIDEO_4K_CHUNK_SIZE: usize = 512 * 1024;
pub const AEAD_TAG_LEN: usize = 16;
pub const NONCE_LEN: usize = 24;
pub const KEY_LEN: usize = 32;

#[derive(Debug, Error, uniffi::Error)]
pub enum VaultCryptoError {
    #[error("Encryption failed")]
    EncryptFailed,
    #[error("Decryption or authentication failed")]
    AuthFailed,
    #[error("Invalid key or nonce length")]
    InvalidParams,
}

/// Derives deterministic 24-byte sub-nonce: `base_nonce XOR LE64(chunk_index)`.
pub fn derive_chunk_nonce(base_nonce: &[u8; NONCE_LEN], chunk_index: u64) -> [u8; NONCE_LEN] {
    let mut nonce = *base_nonce;
    let idx_bytes = chunk_index.to_le_bytes();
    for (slot, byte) in nonce.iter_mut().take(8).zip(idx_bytes.iter()) {
        *slot ^= *byte;
    }
    nonce
}

fn build_aad(file_uuid: &[u8], chunk_index: u64) -> Vec<u8> {
    let mut aad = Vec::with_capacity(file_uuid.len() + 8);
    aad.extend_from_slice(file_uuid);
    aad.extend_from_slice(&chunk_index.to_le_bytes());
    aad
}

pub fn generate_random_key() -> [u8; KEY_LEN] {
    let mut key = [0u8; KEY_LEN];
    OsRng.fill_bytes(&mut key);
    key
}

pub fn generate_base_nonce() -> [u8; NONCE_LEN] {
    let mut nonce = [0u8; NONCE_LEN];
    OsRng.fill_bytes(&mut nonce);
    nonce
}

pub fn encrypt_chunk(
    master_key: &[u8; KEY_LEN],
    base_nonce: &[u8; NONCE_LEN],
    file_uuid: &[u8],
    chunk_index: u64,
    plaintext: &[u8],
) -> Result<Vec<u8>, VaultCryptoError> {
    let cipher = XChaCha20Poly1305::new(master_key.into());
    let sub_nonce = derive_chunk_nonce(base_nonce, chunk_index);
    let aad = build_aad(file_uuid, chunk_index);
    cipher
        .encrypt(
            XNonce::from_slice(&sub_nonce),
            Payload {
                msg: plaintext,
                aad: &aad,
            },
        )
        .map_err(|_| VaultCryptoError::EncryptFailed)
}

pub fn decrypt_chunk(
    master_key: &[u8; KEY_LEN],
    base_nonce: &[u8; NONCE_LEN],
    file_uuid: &[u8],
    chunk_index: u64,
    ciphertext: &[u8],
) -> Result<Vec<u8>, VaultCryptoError> {
    let cipher = XChaCha20Poly1305::new(master_key.into());
    let sub_nonce = derive_chunk_nonce(base_nonce, chunk_index);
    let aad = build_aad(file_uuid, chunk_index);
    let result = cipher
        .decrypt(
            XNonce::from_slice(&sub_nonce),
            Payload {
                msg: ciphertext,
                aad: &aad,
            },
        )
        .map_err(|_| VaultCryptoError::AuthFailed);
    let mut tmp = sub_nonce;
    tmp.zeroize();
    result
}

#[uniffi::export]
pub fn vault_encrypt_chunk_ffi(
    mut master_key: Vec<u8>,
    base_nonce: Vec<u8>,
    file_uuid: String,
    chunk_index: u64,
    mut plaintext: Vec<u8>,
) -> Result<Vec<u8>, VaultCryptoError> {
    let key_res: Result<[u8; KEY_LEN], _> = master_key.as_slice().try_into();
    let nonce_res: Result<[u8; NONCE_LEN], _> = base_nonce.as_slice().try_into();
    let res = match (key_res, nonce_res) {
        (Ok(mut key), Ok(nonce)) => {
            let out = encrypt_chunk(&key, &nonce, file_uuid.as_bytes(), chunk_index, &plaintext);
            key.zeroize();
            out
        }
        _ => Err(VaultCryptoError::InvalidParams),
    };
    master_key.zeroize();
    plaintext.zeroize();
    res
}

#[uniffi::export]
pub fn vault_decrypt_chunk_ffi(
    mut master_key: Vec<u8>,
    base_nonce: Vec<u8>,
    file_uuid: String,
    chunk_index: u64,
    ciphertext: Vec<u8>,
) -> Result<Vec<u8>, VaultCryptoError> {
    let key_res: Result<[u8; KEY_LEN], _> = master_key.as_slice().try_into();
    let nonce_res: Result<[u8; NONCE_LEN], _> = base_nonce.as_slice().try_into();
    let res = match (key_res, nonce_res) {
        (Ok(mut key), Ok(nonce)) => {
            let out = decrypt_chunk(&key, &nonce, file_uuid.as_bytes(), chunk_index, &ciphertext);
            key.zeroize();
            out
        }
        _ => Err(VaultCryptoError::InvalidParams),
    };
    master_key.zeroize();
    res
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn round_trip_chunk_aead() {
        let key = generate_random_key();
        let nonce = generate_base_nonce();
        let uuid = b"aero-file-uuid-1";
        let plain = b"secret gallery photo bytes";

        let ct = encrypt_chunk(&key, &nonce, uuid, 7, plain).expect("encrypt ok");
        assert_ne!(ct.as_slice(), plain);
        let dec = decrypt_chunk(&key, &nonce, uuid, 7, &ct).expect("decrypt ok");
        assert_eq!(dec.as_slice(), plain);
    }

    #[test]
    fn tampered_chunk_or_wrong_index_fails_auth() {
        let key = generate_random_key();
        let nonce = generate_base_nonce();
        let uuid = b"aero-file-uuid-2";
        let mut ct = encrypt_chunk(&key, &nonce, uuid, 3, b"payload").expect("encrypt ok");

        assert!(decrypt_chunk(&key, &nonce, uuid, 4, &ct).is_err());
        ct[0] ^= 0xFF;
        assert!(decrypt_chunk(&key, &nonce, uuid, 3, &ct).is_err());
    }
}
