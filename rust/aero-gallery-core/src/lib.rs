//! Aero Gallery Rust Core — Phase 0 Skeleton
//! Modules will be populated incrementally across Phases 1–4.

pub fn core_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_non_empty() {
        assert!(!core_version().is_empty());
    }
}
