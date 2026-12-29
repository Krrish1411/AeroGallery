//! Aero Gallery Rust Core — Phase 1 Engine
//! Exposes OS-agnostic JXL, EXIF, and Hashing/Histogram helpers via UniFFI.

pub mod exif;
pub mod hash;
pub mod jxl;
pub mod people;
pub mod vault;

uniffi::setup_scaffolding!();

#[uniffi::export]
pub fn core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_non_empty() {
        assert!(!core_version().is_empty());
    }
}
