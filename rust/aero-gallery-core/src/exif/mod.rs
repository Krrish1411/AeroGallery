//! EXIF metadata parser & privacy GPS/EXIF stripper.

use std::io::Cursor;

use exif::{In, Reader, Tag, Value};
use thiserror::Error;

#[derive(Debug, Error, uniffi::Error)]
pub enum ExifError {
    #[error("Failed to parse EXIF header: {detail}")]
    ParseFailed { detail: String },
    #[error("Unsupported or invalid image bytes")]
    InvalidImage,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct RawTagItem {
    pub group: String,
    pub key: String,
    pub value: String,
}

#[derive(Debug, Clone, Default, uniffi::Record)]
pub struct MediaMetadata {
    pub camera_make: Option<String>,
    pub camera_model: Option<String>,
    pub lens_model: Option<String>,
    pub aperture: Option<String>,
    pub shutter_speed: Option<String>,
    pub iso: Option<String>,
    pub focal_length: Option<String>,
    pub flash: Option<String>,
    pub white_balance: Option<String>,
    pub date_taken: Option<String>,
    pub gps_lat: Option<f64>,
    pub gps_lon: Option<f64>,
    pub raw_tags: Vec<RawTagItem>,
}

/// Parses structured EXIF metadata and raw tag dump from image bytes.
#[uniffi::export]
pub fn parse_exif_bytes(bytes: Vec<u8>) -> Result<MediaMetadata, ExifError> {
    let mut cursor = Cursor::new(bytes);
    let exif = Reader::new()
        .read_from_container(&mut cursor)
        .map_err(|e| ExifError::ParseFailed {
            detail: e.to_string(),
        })?;

    let get_str = |tag: Tag| -> Option<String> {
        exif.get_field(tag, In::PRIMARY)
            .map(|f| f.display_value().with_unit(&exif).to_string())
    };

    let mut raw_tags = Vec::new();
    for field in exif.fields() {
        raw_tags.push(RawTagItem {
            group: field.ifd_num.to_string(),
            key: field.tag.to_string(),
            value: field.display_value().with_unit(&exif).to_string(),
        });
    }

    let gps_lat = parse_gps_coord(
        exif.get_field(Tag::GPSLatitude, In::PRIMARY)
            .map(|f| &f.value),
        get_str(Tag::GPSLatitudeRef).as_deref(),
    );
    let gps_lon = parse_gps_coord(
        exif.get_field(Tag::GPSLongitude, In::PRIMARY)
            .map(|f| &f.value),
        get_str(Tag::GPSLongitudeRef).as_deref(),
    );

    Ok(MediaMetadata {
        camera_make: get_str(Tag::Make),
        camera_model: get_str(Tag::Model),
        lens_model: get_str(Tag::LensModel),
        aperture: get_str(Tag::FNumber),
        shutter_speed: get_str(Tag::ExposureTime),
        iso: get_str(Tag::PhotographicSensitivity),
        focal_length: get_str(Tag::FocalLength),
        flash: get_str(Tag::Flash),
        white_balance: get_str(Tag::WhiteBalance),
        date_taken: get_str(Tag::DateTimeOriginal),
        gps_lat,
        gps_lon,
        raw_tags,
    })
}

/// Strips JPEG APP1 (EXIF/XMP), APP13 (IPTC), COM segments, and trailing data after EOI
/// (e.g. motion-photo video payloads) while preserving a minimal 1-tag Orientation APP1 if != 1.
#[uniffi::export]
pub fn strip_jpeg_metadata(bytes: Vec<u8>) -> Result<Vec<u8>, ExifError> {
    if bytes.len() < 4 || bytes[0] != 0xFF || bytes[1] != 0xD8 {
        return Err(ExifError::InvalidImage);
    }

    let orientation = read_exif_orientation(&bytes).unwrap_or(1);
    let mut orientation_pending = (2..=8).contains(&orientation);

    let mut out = Vec::with_capacity(bytes.len());
    out.extend_from_slice(&[0xFF, 0xD8]);

    let mut pos = 2;
    while pos + 1 < bytes.len() {
        if bytes[pos] != 0xFF {
            if orientation_pending {
                out.extend_from_slice(&build_minimal_orientation_app1(orientation));
                orientation_pending = false;
            }
            out.extend_from_slice(&bytes[pos..]);
            break;
        }
        while pos < bytes.len() && bytes[pos] == 0xFF {
            pos += 1;
        }
        if pos >= bytes.len() {
            break;
        }
        let marker = bytes[pos];
        let seg_start = pos - 1;
        // Start of Scan / EOI: copy up to the first EOI marker (0xFF 0xD9) to drop trailing motion-photo data.
        if marker == 0xDA {
            if orientation_pending {
                out.extend_from_slice(&build_minimal_orientation_app1(orientation));
                orientation_pending = false;
            }
            let scan_end = find_jpeg_eoi(&bytes, pos + 1).unwrap_or(bytes.len());
            out.extend_from_slice(&bytes[seg_start..scan_end]);
            break;
        }
        if marker == 0xD9 {
            if orientation_pending {
                out.extend_from_slice(&build_minimal_orientation_app1(orientation));
            }
            out.extend_from_slice(&[0xFF, 0xD9]);
            break;
        }
        if marker == 0x00 || (0xD0..=0xD7).contains(&marker) || marker == 0x01 {
            out.extend_from_slice(&bytes[seg_start..pos + 1]);
            pos += 1;
            continue;
        }
        if pos + 2 >= bytes.len() {
            return Err(ExifError::InvalidImage);
        }
        let seg_len = u16::from_be_bytes([bytes[pos + 1], bytes[pos + 2]]) as usize;
        if seg_len < 2 || pos + 1 + seg_len > bytes.len() {
            return Err(ExifError::InvalidImage);
        }

        // Drop APP1 (EXIF/XMP), APP12 (Ducky/picture info), APP13 (IPTC), and COM segments.
        // Preserve APP0 (JFIF), APP14 (Adobe CMYK/YCCK color transform), and ICC APP2 profiles.
        let is_metadata_segment =
            marker == 0xE1 || marker == 0xEC || marker == 0xED || marker == 0xFE;
        let is_non_icc_app2 =
            marker == 0xE2 && !bytes[pos + 3..pos + 1 + seg_len].starts_with(b"ICC_PROFILE\0");
        if marker == 0xE0 {
            out.extend_from_slice(&bytes[seg_start..pos + 1 + seg_len]);
            if orientation_pending {
                out.extend_from_slice(&build_minimal_orientation_app1(orientation));
                orientation_pending = false;
            }
        } else {
            if orientation_pending && !is_metadata_segment {
                out.extend_from_slice(&build_minimal_orientation_app1(orientation));
                orientation_pending = false;
            }
            if !is_metadata_segment && !is_non_icc_app2 {
                out.extend_from_slice(&bytes[seg_start..pos + 1 + seg_len]);
            }
        }
        pos += 1 + seg_len;
    }

    Ok(out)
}

fn read_exif_orientation(bytes: &[u8]) -> Option<u16> {
    let mut cursor = Cursor::new(bytes);
    let exif = Reader::new().read_from_container(&mut cursor).ok()?;
    exif.get_field(Tag::Orientation, In::PRIMARY)?
        .value
        .get_uint(0)
        .map(|v| v as u16)
}

fn find_jpeg_eoi(bytes: &[u8], start: usize) -> Option<usize> {
    let mut i = start;
    while i + 1 < bytes.len() {
        if bytes[i] == 0xFF && bytes[i + 1] == 0xD9 {
            return Some(i + 2);
        }
        i += 1;
    }
    None
}

fn build_minimal_orientation_app1(orientation: u16) -> Vec<u8> {
    // APP1 marker + length (34 bytes = 2 + 6 + 26)
    let mut seg = Vec::with_capacity(36);
    seg.extend_from_slice(&[0xFF, 0xE1, 0x00, 0x22]);
    seg.extend_from_slice(b"Exif\0\0");
    // Little-endian TIFF header: "II", 0x002A, offset to IFD0 = 8
    seg.extend_from_slice(&[0x49, 0x49, 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00]);
    // IFD0 entry count = 1
    seg.extend_from_slice(&[0x01, 0x00]);
    // Tag Orientation (0x0112), Type SHORT (3), Count 1, Value orientation
    seg.extend_from_slice(&[0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00]);
    seg.extend_from_slice(&orientation.to_le_bytes());
    seg.extend_from_slice(&[0x00, 0x00]);
    // Next IFD offset = 0
    seg.extend_from_slice(&[0x00, 0x00, 0x00, 0x00]);
    seg
}

fn parse_gps_coord(value: Option<&Value>, reference: Option<&str>) -> Option<f64> {
    let Value::Rational(rationals) = value? else {
        return None;
    };
    if rationals.len() < 3 {
        return None;
    }
    let deg = rationals[0].to_f64();
    let min = rationals[1].to_f64();
    let sec = rationals[2].to_f64();
    let mut decimal = deg + min / 60.0 + sec / 3600.0;
    if let Some(r) = reference {
        if r.contains('S') || r.contains('W') {
            decimal = -decimal;
        }
    }
    Some(decimal)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn strips_app1_exif_and_com_segments() {
        let mut jpeg = vec![0xFF, 0xD8];
        // APP1 segment (payload: "Exif\0\0" -> len = 2 + 6 = 8)
        jpeg.extend_from_slice(&[0xFF, 0xE1, 0x00, 0x08]);
        jpeg.extend_from_slice(b"Exif\0\0");
        // COM segment (payload: "test" -> len = 2 + 4 = 6)
        jpeg.extend_from_slice(&[0xFF, 0xFE, 0x00, 0x06]);
        jpeg.extend_from_slice(b"test");
        // APP0 segment (kept: len = 2 + 4 = 6)
        jpeg.extend_from_slice(&[0xFF, 0xE0, 0x00, 0x06]);
        jpeg.extend_from_slice(b"JFIF");
        // SOS + dummy payload + EOI
        jpeg.extend_from_slice(&[0xFF, 0xDA, 0x00, 0x04, 0x01, 0x02, 0xFF, 0xD9]);

        let stripped = strip_jpeg_metadata(jpeg).expect("strip should succeed");
        assert!(!stripped.windows(2).any(|w| w == [0xFF, 0xE1]));
        assert!(!stripped.windows(2).any(|w| w == [0xFF, 0xFE]));
        assert!(stripped.windows(2).any(|w| w == [0xFF, 0xE0]));
        assert!(stripped.ends_with(&[0xFF, 0xD9]));
    }

    #[test]
    fn rejects_non_jpeg_bytes() {
        assert!(strip_jpeg_metadata(vec![0x89, 0x50, 0x4E, 0x47]).is_err());
    }

    #[test]
    fn preserves_orientation_and_strips_trailing_payload_after_eoi() {
        let mut jpeg = vec![0xFF, 0xD8];
        // Minimal EXIF APP1 with Orientation = 6 (90 deg CW portrait)
        jpeg.extend_from_slice(&build_minimal_orientation_app1(6));
        // COM segment (must be dropped)
        jpeg.extend_from_slice(&[0xFF, 0xFE, 0x00, 0x06]);
        jpeg.extend_from_slice(b"drop");
        // SOS + dummy payload + EOI + trailing motion-photo clip bytes
        jpeg.extend_from_slice(&[0xFF, 0xDA, 0x00, 0x04, 0x01, 0x02, 0xFF, 0xD9]);
        jpeg.extend_from_slice(b"TRAILING_MOTION_VIDEO_BYTES");

        let stripped = strip_jpeg_metadata(jpeg).expect("strip should succeed");
        assert!(stripped.ends_with(&[0xFF, 0xD9]));
        assert!(!stripped.windows(8).any(|w| w == b"TRAILING"));
        assert!(!stripped.windows(4).any(|w| w == b"drop"));
        assert_eq!(read_exif_orientation(&stripped), Some(6));
    }

    #[test]
    fn strips_app2_mpf_and_app12_while_preserving_icc_profile() {
        let mut jpeg = vec![0xFF, 0xD8];
        // APP2 ICC_PROFILE\0 (must be kept)
        let icc = b"ICC_PROFILE\0data";
        jpeg.extend_from_slice(&[0xFF, 0xE2]);
        jpeg.extend_from_slice(&((icc.len() + 2) as u16).to_be_bytes());
        jpeg.extend_from_slice(icc);
        // APP2 MPF\0 (must be stripped)
        let mpf = b"MPF\0secret_thumb";
        jpeg.extend_from_slice(&[0xFF, 0xE2]);
        jpeg.extend_from_slice(&((mpf.len() + 2) as u16).to_be_bytes());
        jpeg.extend_from_slice(mpf);
        // APP12 (must be stripped)
        let app12 = b"Ducky_meta";
        jpeg.extend_from_slice(&[0xFF, 0xEC]);
        jpeg.extend_from_slice(&((app12.len() + 2) as u16).to_be_bytes());
        jpeg.extend_from_slice(app12);
        // SOS + EOI
        jpeg.extend_from_slice(&[0xFF, 0xDA, 0x00, 0x04, 0x01, 0x02, 0xFF, 0xD9]);

        let stripped = strip_jpeg_metadata(jpeg).expect("strip should succeed");
        assert!(stripped.windows(12).any(|w| w == b"ICC_PROFILE\0"));
        assert!(!stripped.windows(4).any(|w| w == b"MPF\0"));
        assert!(!stripped.windows(5).any(|w| w == b"Ducky"));
    }
}
