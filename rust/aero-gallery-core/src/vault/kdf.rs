//! Argon2id PIN derivation & 3 fixed-size opaque header key slots (Real, Decoy, Recovery).
//! Decoy slot presence is cryptographically indistinguishable from random noise.

use argon2::{Algorithm, Argon2, Params, Version};
use rand_core::{OsRng, RngCore};
use zeroize::Zeroize;

use super::crypto::{
    decrypt_chunk, encrypt_chunk, generate_base_nonce, VaultCryptoError, KEY_LEN, NONCE_LEN,
};

pub const SALT_LEN: usize = 16;
pub const SLOT_COUNT: usize = 3; // [0]=Real, [1]=Decoy, [2]=Recovery

#[derive(Debug, Clone)]
pub struct VaultKeySlot {
    pub salt: [u8; SALT_LEN],
    pub nonce: [u8; NONCE_LEN],
    pub wrapped_key: Vec<u8>,
}

#[derive(Debug, Clone)]
pub struct VaultHeader {
    pub magic: [u8; 4],
    pub version: u8,
    pub slots: [VaultKeySlot; SLOT_COUNT],
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum UnlockedSlotKind {
    Real,
    Decoy,
    Recovery,
}

/// Derives a 32-byte wrapping key from secret bytes (PIN or Recovery Key) using Argon2id.
pub fn derive_key_argon2id(secret: &[u8], salt: &[u8; SALT_LEN]) -> [u8; KEY_LEN] {
    // Tuned mobile Argon2id parameters: 32 MiB memory, 3 iterations, 1 lane.
    let params = Params::new(32 * 1024, 3, 1, Some(KEY_LEN)).expect("valid argon2 params");
    let argon2 = Argon2::new(Algorithm::Argon2id, Version::V0x13, params);
    let mut out = [0u8; KEY_LEN];
    argon2
        .hash_password_into(secret, salt, &mut out)
        .expect("argon2id derive");
    out
}

#[uniffi::export]
pub fn vault_derive_key_ffi(
    mut secret: Vec<u8>,
    salt: Vec<u8>,
) -> Result<Vec<u8>, VaultCryptoError> {
    let salt_arr: [u8; SALT_LEN] = match salt.try_into() {
        Ok(arr) => arr,
        Err(_) => {
            secret.zeroize();
            return Err(VaultCryptoError::InvalidParams);
        }
    };
    let mut derived = derive_key_argon2id(&secret, &salt_arr);
    secret.zeroize();
    let out = derived.to_vec();
    derived.zeroize();
    Ok(out)
}

fn wrap_key(secret: &[u8], master_key: &[u8; KEY_LEN], slot_id: u64) -> VaultKeySlot {
    let mut salt = [0u8; SALT_LEN];
    OsRng.fill_bytes(&mut salt);
    let nonce = generate_base_nonce();
    let mut kek = derive_key_argon2id(secret, &salt);
    let wrapped_key =
        encrypt_chunk(&kek, &nonce, b"AGV1_SLOT", slot_id, master_key).expect("wrap slot");
    kek.zeroize();
    VaultKeySlot {
        salt,
        nonce,
        wrapped_key,
    }
}

fn create_opaque_dummy_slot() -> VaultKeySlot {
    let mut salt = [0u8; SALT_LEN];
    let mut wrapped_key = vec![0u8; KEY_LEN + 16];
    OsRng.fill_bytes(&mut salt);
    OsRng.fill_bytes(&mut wrapped_key);
    VaultKeySlot {
        salt,
        nonce: generate_base_nonce(),
        wrapped_key,
    }
}

pub fn create_vault_header(
    real_pin: &str,
    real_master_key: &[u8; KEY_LEN],
    recovery_secret: &[u8],
    decoy_pin_and_key: Option<(&str, &[u8; KEY_LEN])>,
) -> VaultHeader {
    let real_slot = wrap_key(real_pin.as_bytes(), real_master_key, 0);
    let decoy_slot = match decoy_pin_and_key {
        Some((pin, key)) => wrap_key(pin.as_bytes(), key, 1),
        None => create_opaque_dummy_slot(),
    };
    let recovery_slot = wrap_key(recovery_secret, real_master_key, 2);
    VaultHeader {
        magic: *b"AGV1",
        version: 1,
        slots: [real_slot, decoy_slot, recovery_slot],
    }
}

pub fn try_unlock_header(
    header: &VaultHeader,
    secret: &[u8],
) -> Option<(UnlockedSlotKind, [u8; KEY_LEN])> {
    let kinds = [
        UnlockedSlotKind::Real,
        UnlockedSlotKind::Decoy,
        UnlockedSlotKind::Recovery,
    ];
    for (idx, slot) in header.slots.iter().enumerate() {
        let mut kek = derive_key_argon2id(secret, &slot.salt);
        let attempt = decrypt_chunk(
            &kek,
            &slot.nonce,
            b"AGV1_SLOT",
            idx as u64,
            &slot.wrapped_key,
        );
        kek.zeroize();
        if let Ok(plain) = attempt {
            if plain.len() == KEY_LEN {
                let mut mk = [0u8; KEY_LEN];
                mk.copy_from_slice(&plain);
                return Some((kinds[idx], mk));
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::vault::crypto::generate_random_key;

    #[test]
    fn unlocks_real_decoy_and_recovery_independently() {
        let real_key = generate_random_key();
        let decoy_key = generate_random_key();
        let recovery = b"AB12-CD34-EF56-GH78-JK90-MN23";
        let header = create_vault_header("1234", &real_key, recovery, Some(("9999", &decoy_key)));

        let (kind_r, key_r) = try_unlock_header(&header, b"1234").expect("real unlock");
        assert_eq!(kind_r, UnlockedSlotKind::Real);
        assert_eq!(key_r, real_key);

        let (kind_d, key_d) = try_unlock_header(&header, b"9999").expect("decoy unlock");
        assert_eq!(kind_d, UnlockedSlotKind::Decoy);
        assert_eq!(key_d, decoy_key);
        assert_ne!(key_d, real_key);

        let (kind_rec, key_rec) = try_unlock_header(&header, recovery).expect("recovery unlock");
        assert_eq!(kind_rec, UnlockedSlotKind::Recovery);
        assert_eq!(key_rec, real_key);

        assert!(try_unlock_header(&header, b"0000").is_none());
    }
}
