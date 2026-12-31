//! 12-chunk sliding-window RAM ring buffer (`n..n+11`) with O(1) seek
//! and mandatory `zeroize` overwrite on every evicted slot and on drop.

use std::fs;
use std::path::Path;
use std::sync::Mutex;
use zeroize::Zeroize;

use crate::vault::crypto::{decrypt_chunk, VaultCryptoError, KEY_LEN, NONCE_LEN};

pub const RING_WINDOW_SLOTS: usize = 12;

#[derive(Default)]
struct RingSlot {
    chunk_index: Option<u64>,
    data: Vec<u8>,
}

impl RingSlot {
    fn wipe(&mut self) {
        self.data.zeroize();
        self.data.clear();
        self.chunk_index = None;
    }
}

pub struct VaultRingBuffer {
    chunk_size: usize,
    total_size: u64,
    current_chunk: u64,
    prefetch_generation: u64,
    slots: Vec<RingSlot>,
}

impl VaultRingBuffer {
    pub fn new(chunk_size: usize, total_size: u64) -> Self {
        let slots = (0..RING_WINDOW_SLOTS)
            .map(|_| RingSlot::default())
            .collect();
        Self {
            chunk_size: chunk_size.max(1),
            total_size,
            current_chunk: 0,
            prefetch_generation: 0,
            slots,
        }
    }

    pub fn chunk_size(&self) -> usize {
        self.chunk_size
    }

    pub fn total_size(&self) -> u64 {
        self.total_size
    }

    pub fn current_chunk(&self) -> u64 {
        self.current_chunk
    }

    pub fn prefetch_generation(&self) -> u64 {
        self.prefetch_generation
    }

    /// Reads bytes starting at `offset`, hydrating missing chunks via `loader`
    /// and immediately zeroizing any evicted slot outside `target_chunk..target_chunk+11`.
    pub fn read_at<F>(&mut self, byte_offset: u64, len: usize, mut loader: F) -> Vec<u8>
    where
        F: FnMut(u64) -> Option<Vec<u8>>,
    {
        if byte_offset >= self.total_size || len == 0 {
            return Vec::new();
        }
        let target_chunk = byte_offset / self.chunk_size as u64;
        if target_chunk != self.current_chunk {
            self.evict_before(target_chunk);
            self.current_chunk = target_chunk;
        }

        let end = (byte_offset + len as u64).min(self.total_size);
        let mut out = Vec::with_capacity((end - byte_offset) as usize);
        let mut cursor = byte_offset;

        while cursor < end {
            let chunk_idx = cursor / self.chunk_size as u64;
            let in_chunk = (cursor % self.chunk_size as u64) as usize;
            self.ensure_loaded(chunk_idx, &mut loader);
            let slot_idx = (chunk_idx as usize) % RING_WINDOW_SLOTS;
            let slot = &self.slots[slot_idx];
            if slot.chunk_index != Some(chunk_idx) || in_chunk >= slot.data.len() {
                break;
            }
            let take = ((end - cursor) as usize).min(slot.data.len() - in_chunk);
            out.extend_from_slice(&slot.data[in_chunk..in_chunk + take]);
            cursor += take as u64;
        }
        out
    }

    /// O(1) seek: bumps prefetch generation, zeroizes stale slots, updates active chunk.
    pub fn seek(&mut self, byte_offset: u64) -> u64 {
        let clamped = byte_offset.min(self.total_size);
        let target_chunk = clamped / self.chunk_size as u64;
        self.prefetch_generation = self.prefetch_generation.wrapping_add(1);
        self.zeroize_all();
        self.current_chunk = target_chunk;
        target_chunk
    }

    pub fn evict_before(&mut self, keep_from: u64) {
        for slot in &mut self.slots {
            if let Some(idx) = slot.chunk_index {
                if idx < keep_from {
                    slot.wipe();
                }
            }
        }
    }

    pub fn zeroize_all(&mut self) {
        for slot in &mut self.slots {
            slot.wipe();
        }
    }

    pub fn loaded_slot_count(&self) -> usize {
        self.slots
            .iter()
            .filter(|s| s.chunk_index.is_some())
            .count()
    }

    fn ensure_loaded<F>(&mut self, chunk_idx: u64, loader: &mut F)
    where
        F: FnMut(u64) -> Option<Vec<u8>>,
    {
        let slot_idx = (chunk_idx as usize) % RING_WINDOW_SLOTS;
        if self.slots[slot_idx].chunk_index == Some(chunk_idx) {
            return;
        }
        self.slots[slot_idx].wipe();
        if let Some(bytes) = loader(chunk_idx) {
            self.slots[slot_idx].chunk_index = Some(chunk_idx);
            self.slots[slot_idx].data = bytes;
        }
    }
}

impl Drop for VaultRingBuffer {
    fn drop(&mut self) {
        self.zeroize_all();
    }
}

/// Exported single-chunk decryptor so Kotlin never loads whole encrypted files into RAM.
#[uniffi::export]
pub fn decrypt_vault_chunk_at(
    dir_path: String,
    mut master_key: Vec<u8>,
    base_nonce: Vec<u8>,
    file_uuid: String,
    chunk_index: u64,
) -> Result<Vec<u8>, VaultCryptoError> {
    let key_res: Result<[u8; KEY_LEN], _> = master_key.as_slice().try_into();
    let nonce_res: Result<[u8; NONCE_LEN], _> = base_nonce.as_slice().try_into();
    let res = match (key_res, nonce_res) {
        (Ok(mut key), Ok(nonce)) => {
            let chunk_path = Path::new(&dir_path).join(format!("c_{chunk_index}.bin"));
            let out = fs::read(chunk_path)
                .map_err(|_| VaultCryptoError::AuthFailed)
                .and_then(|ct| decrypt_chunk(&key, &nonce, file_uuid.as_bytes(), chunk_index, &ct));
            key.zeroize();
            out
        }
        _ => Err(VaultCryptoError::InvalidParams),
    };
    master_key.zeroize();
    res
}

/// Thread-safe UniFFI sliding-window streaming reader backed by `VaultRingBuffer`.
#[derive(uniffi::Object)]
pub struct VaultStreamReader {
    dir_path: String,
    file_uuid: String,
    key: [u8; KEY_LEN],
    base_nonce: [u8; NONCE_LEN],
    inner: Mutex<VaultRingBuffer>,
}

#[uniffi::export]
impl VaultStreamReader {
    #[uniffi::constructor]
    pub fn new(
        dir_path: String,
        file_uuid: String,
        master_key: Vec<u8>,
        base_nonce: Vec<u8>,
        chunk_size: u32,
        total_size: u64,
    ) -> Result<Self, VaultCryptoError> {
        let key: [u8; KEY_LEN] = master_key
            .try_into()
            .map_err(|_| VaultCryptoError::InvalidParams)?;
        let nonce: [u8; NONCE_LEN] = base_nonce
            .try_into()
            .map_err(|_| VaultCryptoError::InvalidParams)?;
        Ok(Self {
            dir_path,
            file_uuid,
            key,
            base_nonce: nonce,
            inner: Mutex::new(VaultRingBuffer::new(chunk_size as usize, total_size)),
        })
    }

    pub fn read_slice(&self, offset: u64, len: u32) -> Vec<u8> {
        let Ok(mut ring) = self.inner.lock() else {
            return Vec::new();
        };
        let dir = &self.dir_path;
        let uuid = self.file_uuid.as_bytes();
        let key = &self.key;
        let nonce = &self.base_nonce;
        ring.read_at(offset, len as usize, |chunk_idx| {
            let path = Path::new(dir).join(format!("c_{chunk_idx}.bin"));
            let ct = fs::read(path).ok()?;
            decrypt_chunk(key, nonce, uuid, chunk_idx, &ct).ok()
        })
    }

    pub fn seek_to(&self, offset: u64) -> u64 {
        self.inner.lock().map(|mut r| r.seek(offset)).unwrap_or(0)
    }

    pub fn zeroize_buffer(&self) {
        if let Ok(mut ring) = self.inner.lock() {
            ring.zeroize_all();
        }
    }
}

impl Drop for VaultStreamReader {
    fn drop(&mut self) {
        self.key.zeroize();
        self.base_nonce.zeroize();
        self.zeroize_buffer();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sequential_read_evicts_and_seeks_in_o1() {
        let chunk_size = 4;
        let data: Vec<u8> = (0u8..80u8).collect();
        let mut ring = VaultRingBuffer::new(chunk_size, data.len() as u64);

        let loader = |idx: u64| -> Option<Vec<u8>> {
            let start = (idx as usize) * chunk_size;
            let end = (start + chunk_size).min(data.len());
            if start < data.len() {
                Some(data[start..end].to_vec())
            } else {
                None
            }
        };

        let slice = ring.read_at(2, 10, loader);
        assert_eq!(slice, &data[2..12]);
        assert!(ring.loaded_slot_count() > 0);

        let gen_before = ring.prefetch_generation();
        let target_chunk = ring.seek(40);
        assert_eq!(target_chunk, 10);
        assert_ne!(ring.prefetch_generation(), gen_before);
        assert_eq!(ring.loaded_slot_count(), 0);

        let jumped = ring.read_at(40, 8, loader);
        assert_eq!(jumped, &data[40..48]);

        ring.zeroize_all();
        assert_eq!(ring.loaded_slot_count(), 0);
    }
}
