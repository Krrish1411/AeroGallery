//! EXIF metadata parser & privacy GPS/EXIF stripper.

use std::io::Cursor;

use exif::{In, Reader, Tag, Value};
use thiserror::Error;

#[derive(Debug, Error, uniffi::Error)]
pub enum ExifError {
    #[error("Failed to parse EXIF header: {message}")]
    ParseFailed { message: String },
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
            message: e.to_string(),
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

/// Strips JPEG APP1 (EXIF/XMP), APP13 (IPTC), and COM segments without re-encoding pixels.
#[uniffi::export]
pub fn strip_jpeg_metadata(bytes: Vec<u8>) -> Result<Vec<u8>, ExifError> {
    if bytes.len() < 4 || bytes[0] != 0xFF || bytes[1] != 0xD8 {
        return Err(ExifError::InvalidImage);
    }

    let mut out = Vec::with_capacity(bytes.len());
    out.extend_from_slice(&[0xFF, 0xD8]);

    let mut pos = 2;
    while pos + 1 < bytes.len() {
        if bytes[pos] != 0xFF {
            out.extend_from_slice(&bytes[pos..]);
            break;
        }
        let marker = bytes[pos + 1];
        // Start of Scan: copy remaining compressed bitstream untouched
        if marker == 0xDA || marker == 0xD9 {
            out.extend_from_slice(&bytes[pos..]);
            break;
        }
        if marker == 0x00 || (0xD0..=0xD7).contains(&marker) || marker == 0x01 {
            out.extend_from_slice(&bytes[pos..pos + 2]);
            pos += 2;
            continue;
        }
        if pos + 3 >= bytes.len() {
            return Err(ExifError::InvalidImage);
        }
        let seg_len = u16::from_be_bytes([bytes[pos + 2], bytes[pos + 3]]) as usize;
        if seg_len < 2 || pos + 2 + seg_len > bytes.len() {
            return Err(ExifError::InvalidImage);
        }

        // Drop APP1 (EXIF/XMP), APP13 (IPTC), and COM comment segments
        let is_metadata_segment = marker == 0xE1 || marker == 0xED || marker == 0xFE;
        if !is_metadata_segment {
            out.extend_from_slice(&bytes[pos..pos + 2 + seg_len]);
        }
        pos += 2 + seg_len;
    }

    Ok(out)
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
}
