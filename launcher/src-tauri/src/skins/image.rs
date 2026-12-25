//! What counts as a skin, and which model it was drawn for. What's kept and sent is written again from the pixels, so
//! nothing else in a player's file, such as who made it and where, goes along.

use std::io::Cursor;

use png::{BitDepth, ColorType, Decoder, Encoder, Limits, Transformations};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};

use crate::hash::to_hex;

/// Far more than a skin takes, and little enough to read at once.
pub const MOST_BYTES: u64 = 1024 * 1024;
const MOST_MEMORY: usize = 8 * 1024 * 1024;

/// How wide the arms are: four pixels, or three.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Model {
    Classic,
    Slim,
}

impl Model {
    pub fn name(self) -> &'static str {
        match self {
            Self::Classic => "classic",
            Self::Slim => "slim",
        }
    }
}

/// Why a picture can't be used.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Flaw {
    NotPng,
    Damaged,
    Size(u32, u32),
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Picture {
    pub width: u32,
    pub height: u32,
    /// Four bytes each: red, green, blue and how solid it is.
    pixels: Vec<u8>,
}

/// Left, top, width and height.
type Area = (u32, u32, u32, u32);

/// The strips beside the arms that only a classic skin uses.
const CLASSIC_ONLY: [Area; 4] = [
    (50, 16, 2, 4),
    (54, 20, 2, 12),
    (42, 48, 2, 4),
    (46, 52, 2, 12),
];

fn is_skin(width: u32, height: u32) -> bool {
    width == 64 && (height == 64 || height == 32)
}

/// Capes are twice as wide as high. Mojang's own are 64 by 32.
fn is_cape(width: u32, height: u32) -> bool {
    width == height * 2 && (64..=1024).contains(&width)
}

fn read(data: &[u8], fits: fn(u32, u32) -> bool) -> Result<Picture, Flaw> {
    if !data.starts_with(b"\x89PNG\r\n\x1a\n") {
        return Err(Flaw::NotPng);
    }
    let limits = Limits { bytes: MOST_MEMORY };
    let mut decoder = Decoder::new_with_limits(Cursor::new(data), limits);
    decoder.set_transformations(Transformations::normalize_to_color8());
    let mut reader = decoder.read_info().map_err(|_| Flaw::Damaged)?;
    let (width, height) = (reader.info().width, reader.info().height);
    // Known before anything is unpacked, so a huge picture costs nothing.
    if !fits(width, height) {
        return Err(Flaw::Size(width, height));
    }
    let mut raw = vec![0; reader.output_buffer_size().ok_or(Flaw::Damaged)?];
    let frame = reader.next_frame(&mut raw).map_err(|_| Flaw::Damaged)?;
    raw.truncate(frame.buffer_size());
    let pixels: Vec<u8> = match frame.color_type {
        ColorType::Rgba => raw,
        ColorType::Rgb => {
            let pixels = raw.as_chunks::<3>().0.iter();
            pixels.flat_map(|[r, g, b]| [*r, *g, *b, 255]).collect()
        }
        ColorType::GrayscaleAlpha => {
            let pixels = raw.as_chunks::<2>().0.iter();
            pixels.flat_map(|[g, a]| [*g, *g, *g, *a]).collect()
        }
        ColorType::Grayscale => raw.iter().flat_map(|g| [*g, *g, *g, 255]).collect(),
        ColorType::Indexed => return Err(Flaw::Damaged),
    };
    // An animated picture's first frame can be smaller than the picture.
    if pixels.len() != (width * height * 4) as usize {
        return Err(Flaw::Damaged);
    }
    Ok(Picture {
        width,
        height,
        pixels,
    })
}

pub fn skin(data: &[u8]) -> Result<Picture, Flaw> {
    read(data, is_skin)
}

pub fn cape(data: &[u8]) -> Result<Picture, Flaw> {
    read(data, is_cape)
}

impl Picture {
    fn at(&self, x: u32, y: u32) -> [u8; 4] {
        let start = ((y * self.width + x) * 4) as usize;
        [0, 1, 2, 3].map(|i| self.pixels[start + i])
    }

    /// A first guess. A slim skin leaves two strips beside each arm unused: see-through, or all black or white where a
    /// program filled them in.
    pub fn model(&self) -> Model {
        // The old kind is from before there were slim arms.
        if self.height == 32 {
            return Model::Classic;
        }
        let strips = CLASSIC_ONLY
            .iter()
            .flat_map(|(left, top, width, height)| {
                (0..width * height).map(move |i| (left + i % width, top + i / width))
            })
            .map(|(x, y)| self.at(x, y));
        let unused = strips.clone().any(|p| p[3] < 128)
            || strips.clone().all(|p| p == [0, 0, 0, 255])
            || strips.clone().all(|p| p == [255; 4]);
        if unused {
            Model::Slim
        } else {
            Model::Classic
        }
    }

    /// The same for the same picture, however its file was written. The colour of a see-through pixel doesn't count.
    pub fn fingerprint(&self) -> String {
        let mut hasher = Sha256::new();
        hasher.update(self.height.to_be_bytes());
        for pixel in self.pixels.as_chunks::<4>().0 {
            hasher.update(if pixel[3] == 0 { &[0; 4] } else { pixel });
        }
        to_hex(&hasher.finalize()[..16])
    }

    pub fn to_png(&self) -> Result<Vec<u8>, Flaw> {
        let mut data = Vec::new();
        let mut encoder = Encoder::new(&mut data, self.width, self.height);
        encoder.set_color(ColorType::Rgba);
        encoder.set_depth(BitDepth::Eight);
        let mut writer = encoder.write_header().map_err(|_| Flaw::Damaged)?;
        writer
            .write_image_data(&self.pixels)
            .map_err(|_| Flaw::Damaged)?;
        writer.finish().map_err(|_| Flaw::Damaged)?;
        Ok(data)
    }
}

#[cfg(test)]
pub mod tests {
    use super::*;

    pub const SOLID: [u8; 4] = [90, 120, 60, 255];

    /// A picture of one colour, with rectangles of other colours on it.
    pub fn painted(
        width: u32,
        height: u32,
        colour: [u8; 4],
        patches: &[(Area, [u8; 4])],
    ) -> Vec<u8> {
        let mut pixels = colour.repeat((width * height) as usize);
        for ((left, top, wide, high), colour) in patches {
            for (x, y) in (0..wide * high).map(|i| (left + i % wide, top + i / wide)) {
                let start = ((y * width + x) * 4) as usize;
                pixels[start..start + 4].copy_from_slice(colour);
            }
        }
        let picture = Picture {
            width,
            height,
            pixels,
        };
        picture.to_png().unwrap()
    }

    fn written(width: u32, height: u32, colour: ColorType, depth: BitDepth, raw: &[u8]) -> Vec<u8> {
        let mut data = Vec::new();
        let mut encoder = Encoder::new(&mut data, width, height);
        encoder.set_color(colour);
        encoder.set_depth(depth);
        if colour == ColorType::Indexed {
            encoder.set_palette(vec![90, 120, 60, 1, 2, 3]);
            encoder.set_trns(vec![255, 0]);
        }
        encoder
            .add_text_chunk("Author".into(), "somebody at home".into())
            .unwrap();
        let mut writer = encoder.write_header().unwrap();
        writer.write_image_data(raw).unwrap();
        writer.finish().unwrap();
        data
    }

    #[test]
    fn both_sizes_are_skins_and_nothing_else_is() {
        assert_eq!(skin(&painted(64, 64, SOLID, &[])).unwrap().height, 64);
        assert_eq!(skin(&painted(64, 32, SOLID, &[])).unwrap().height, 32);
        for (width, height) in [(32, 64), (64, 63), (128, 128), (128, 64), (1, 1), (64, 128)] {
            let flaw = skin(&painted(width, height, SOLID, &[])).unwrap_err();
            assert_eq!(flaw, Flaw::Size(width, height));
        }
        assert!(cape(&painted(64, 32, SOLID, &[])).is_ok());
        assert!(cape(&painted(64, 64, SOLID, &[])).is_err());
    }

    #[test]
    fn what_is_not_a_whole_png_is_refused() {
        let good = painted(64, 64, SOLID, &[]);
        for bad in [&b""[..], b"GIF89a", b"<svg/>", b"\xff\xd8\xff\xe0jpeg"] {
            assert_eq!(skin(bad), Err(Flaw::NotPng));
        }
        assert_eq!(skin(&good[..good.len() / 2]), Err(Flaw::Damaged));
        assert_eq!(skin(&good[..20]), Err(Flaw::Damaged));
        let mut changed = good.clone();
        let middle = good.len() / 2;
        changed[middle] ^= 0xff;
        assert_eq!(skin(&changed), Err(Flaw::Damaged));
        // It says it's enormous. Nothing that size is made room for.
        let mut huge = good;
        huge[16..24].copy_from_slice(&[0x7f, 0xff, 0xff, 0xff, 0x7f, 0xff, 0xff, 0xff]);
        assert!(skin(&huge).is_err());
    }

    #[test]
    fn every_kind_of_png_gives_the_same_pixels_and_nothing_else_from_the_file() {
        let plain = skin(&painted(64, 64, SOLID, &[])).unwrap();
        let rgb = written(
            64,
            64,
            ColorType::Rgb,
            BitDepth::Eight,
            &SOLID[..3].repeat(4096),
        );
        let palette = written(64, 64, ColorType::Indexed, BitDepth::One, &[0; 512]);
        let deep: Vec<u8> = SOLID.iter().flat_map(|c| [*c, *c]).collect();
        let deep = written(
            64,
            64,
            ColorType::Rgba,
            BitDepth::Sixteen,
            &deep.repeat(4096),
        );
        for data in [rgb, palette, deep] {
            assert!(data.windows(8).any(|w| w == b"somebody"));
            let read = skin(&data).unwrap();
            assert_eq!(read, plain);
            assert_eq!(read.fingerprint(), plain.fingerprint());
            let again = read.to_png().unwrap();
            assert!(!again.windows(8).any(|w| w == b"somebody"));
            assert_eq!(skin(&again).unwrap(), plain);
        }
        let grey = written(64, 64, ColorType::Grayscale, BitDepth::Eight, &[7; 64 * 64]);
        assert_eq!(skin(&grey).unwrap().at(63, 63), [7, 7, 7, 255]);
    }

    #[test]
    fn slim_arms_are_told_from_the_strips_they_leave_unused() {
        let of = |patches: &[_]| skin(&painted(64, 64, SOLID, patches)).unwrap().model();
        let filled = |colour| CLASSIC_ONLY.map(|strip| (strip, colour));
        assert_eq!(of(&[]), Model::Classic);
        assert_eq!(of(&filled([0; 4])), Model::Slim);
        assert_eq!(of(&filled([0, 0, 0, 255])), Model::Slim);
        assert_eq!(of(&filled([255; 4])), Model::Slim);
        // A black sleeve on one arm is still a sleeve.
        assert_eq!(of(&[(CLASSIC_ONLY[1], [0, 0, 0, 255])]), Model::Classic);
        // A part of a drawing that is see-through somewhere else says nothing about the arms.
        assert_eq!(of(&[((32, 0, 32, 16), [0; 4])]), Model::Classic);
        let old = skin(&painted(64, 32, [0; 4], &[])).unwrap();
        assert_eq!(old.model(), Model::Classic);
    }

    #[test]
    fn hidden_colours_do_not_make_another_skin() {
        let patch = (0, 0, 8, 8);
        let one = skin(&painted(64, 64, SOLID, &[(patch, [1, 2, 3, 0])])).unwrap();
        let two = skin(&painted(64, 64, SOLID, &[(patch, [9, 9, 9, 0])])).unwrap();
        let other = skin(&painted(64, 64, SOLID, &[(patch, [9, 9, 9, 1])])).unwrap();
        assert_eq!(one.fingerprint(), two.fingerprint());
        assert_ne!(one.fingerprint(), other.fingerprint());
    }
}
