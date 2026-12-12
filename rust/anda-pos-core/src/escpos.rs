use crate::logic::PosError;
use crate::models::NativeReceipt;
use base64::{engine::general_purpose::STANDARD as BASE64, Engine as _};
use image::imageops::FilterType;
use image::GenericImageView;
use unicode_normalization::UnicodeNormalization;

/// Normalizes text to safe 7-bit ASCII for ESC/POS hardware thermal printers.
/// Converts Indonesian/non-breaking spaces before stripping non-ASCII characters.
pub fn ascii_text(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    for ch in value.nfd() {
        if ('\u{0300}'..='\u{036f}').contains(&ch) {
            continue;
        }
        match ch {
            '×' => out.push('x'),
            '·' => out.push_str(" - "),
            '–' | '—' => out.push('-'),
            '“' | '”' => out.push('"'),
            '‘' | '’' => out.push('\''),
            '\u{00a0}' | '\u{2007}' | '\u{202f}' | '\t' | '\r' | '\n' | '\u{000c}' | '\u{000b}' => {
                out.push(' ');
            }
            c if (' '..='~').contains(&c) => out.push(c),
            _ => out.push('?'),
        }
    }
    out.trim().to_string()
}

pub fn wrap_receipt_text(value: &str, columns: usize) -> Vec<String> {
    let text = ascii_text(value);
    if text.is_empty() {
        return vec![String::new()];
    }
    let cols = columns.max(4);
    let mut lines = Vec::new();
    let mut rest = text;
    while rest.len() > cols {
        let split_at = rest[..cols]
            .rfind(' ')
            .filter(|&idx| idx >= (cols * 45) / 100)
            .unwrap_or(cols);
        lines.push(rest[..split_at].trim_end().to_string());
        rest = rest[split_at..].trim_start().to_string();
    }
    lines.push(rest);
    lines
}

pub fn format_receipt_row(left: &str, right: &str, columns: usize) -> Vec<String> {
    let cols = columns.max(16);
    let min_gap = 2usize;
    let min_left = (cols / 4).clamp(4, 8);
    let max_right = cols.saturating_sub(min_left + min_gap).max(4);
    let mut right_text = ascii_text(right);
    if right_text.len() > max_right {
        right_text.truncate(max_right);
    }
    let available = cols.saturating_sub(right_text.len() + min_gap).max(min_left);
    let left_lines = wrap_receipt_text(left, available);
    let last_idx = left_lines.len().saturating_sub(1);
    left_lines
        .into_iter()
        .enumerate()
        .map(|(idx, line)| {
            if idx == last_idx {
                let spaces = cols
                    .saturating_sub(line.len() + right_text.len())
                    .max(min_gap);
                format!("{line}{}{right_text}", " ".repeat(spaces))
            } else {
                line
            }
        })
        .collect()
}

/// Decodes a `data:image/...;base64,...` logo and encodes it as ESC/POS `GS v 0` monochrome raster bytes.
pub fn receipt_logo_bytes(data_url: &str, max_width_dots: u32) -> Vec<u8> {
    if !data_url.starts_with("data:image/") {
        return Vec::new();
    }
    let Some((_, b64)) = data_url.split_once(";base64,") else {
        return Vec::new();
    };
    let Ok(raw_bytes) = BASE64.decode(b64.trim()) else {
        return Vec::new();
    };
    let Ok(img) = image::load_from_memory(&raw_bytes) else {
        return Vec::new();
    };
    let (orig_w, orig_h) = img.dimensions();
    if orig_w == 0 || orig_h == 0 {
        return Vec::new();
    }
    let max_w = max_width_dots.clamp(128, 384) as f32;
    let scale = (max_w / orig_w as f32).min(144.0 / orig_h as f32);
    let target_w = (((orig_w as f32 * scale) / 8.0).floor() as u32 * 8).max(8);
    let target_h = ((orig_h as f32 * scale).floor() as u32).max(1);

    let resized = img.resize_exact(target_w, target_h, FilterType::Lanczos3);
    let rgba = resized.to_rgba8();
    let bytes_per_row = (target_w / 8) as usize;
    let mut pixels = vec![0u8; bytes_per_row * target_h as usize];

    for y in 0..target_h {
        for x in 0..target_w {
            let p = rgba.get_pixel(x, y);
            let alpha = p[3] as f32 / 255.0;
            let lum = (0.2126 * p[0] as f32 + 0.7152 * p[1] as f32 + 0.0722 * p[2] as f32) * alpha
                + 255.0 * (1.0 - alpha);
            if lum < 150.0 {
                let idx = (y as usize) * bytes_per_row + (x as usize) / 8;
                pixels[idx] |= 0x80 >> (x % 8);
            }
        }
    }

    let mut out = vec![
        0x1d,
        0x76,
        0x30,
        0x00,
        (bytes_per_row & 0xff) as u8,
        ((bytes_per_row >> 8) & 0xff) as u8,
        (target_h & 0xff) as u8,
        ((target_h >> 8) & 0xff) as u8,
    ];
    out.extend_from_slice(&pixels);
    out.push(b'\n');
    out
}

/// Resolves safe column width for either 58mm (Sunmi V2 built-in Seiko) or 80mm printers.
pub fn resolve_columns(paper_mm: u32, requested_columns: u32, font_style: &str) -> usize {
    if paper_mm <= 58 {
        if font_style == "distinct" || font_style == "sansClean" {
            // Font B (9x17) fits 42 columns on 384-dot 58mm head, while Font A fits 32.
            if requested_columns == 42 {
                42
            } else {
                32
            }
        } else {
            32
        }
    } else if requested_columns == 48 {
        48
    } else {
        42
    }
}

/// Builds raw ESC/POS bytes matching `resto-pos-electron`'s `buildEscPosReceipt`,
/// supporting both 58mm (32/42 cols) and 80mm (42/48 cols) printers.
pub fn build_escpos_receipt(
    receipt: &NativeReceipt,
    font_style: &str,
    paper_mm: u32,
    requested_columns: u32,
    auto_cut: bool,
    requested_feed_lines: u32,
) -> Result<Vec<u8>, PosError> {
    if receipt.rows.is_empty() && receipt.heading.trim().is_empty() {
        return Err(PosError::Validation(
            "Data teks struk tidak valid.".to_string(),
        ));
    }

    let columns = resolve_columns(paper_mm, requested_columns, font_style);
    let feed_lines = requested_feed_lines.clamp(2, 12) as u8;

    let mut out: Vec<u8> = Vec::with_capacity(2048);
    let push_line = |buf: &mut Vec<u8>, value: &str| {
        let mut txt = ascii_text(value);
        if txt.len() > columns {
            txt.truncate(columns);
        }
        buf.extend_from_slice(txt.as_bytes());
        buf.push(b'\n');
    };
    let push_centered = |buf: &mut Vec<u8>, value: &str| {
        for part in wrap_receipt_text(value, columns) {
            push_line(buf, &part);
        }
    };

    // ESC @ - Initialize printer
    out.extend_from_slice(&[0x1b, 0x40]);

    // Respect 384-dot (58mm) and 576-dot (80mm) dot budgets so lines never wrap downward.
    // Specifically, SUNMI V2 58mm ignores ESC M 1 (Font B) and renders 12-dot Font A;
    // adding ESC SP > 0 widens each glyph to 13-14 dots and shrinks 32 columns to 27-29.
    if paper_mm <= 58 {
        if columns == 42 {
            out.extend_from_slice(&[0x1b, 0x4d, 0x01]); // Font B (9x17 -> 378 dots)
        } else {
            out.extend_from_slice(&[0x1b, 0x4d, 0x00]); // Font A (12x24 -> 384 dots)
        }
        out.extend_from_slice(&[0x1b, 0x20, 0x00]); // 0-dot extra char spacing
    } else {
        match font_style {
            "distinct" | "sansClean" => {
                out.extend_from_slice(&[0x1b, 0x4d, 0x01]); // Font B (9x17)
                out.extend_from_slice(&[0x1b, 0x20, if columns >= 48 { 0x01 } else { 0x02 }]);
            }
            "medium" => {
                out.extend_from_slice(&[0x1b, 0x4d, 0x00]); // Font A (12x24)
                out.extend_from_slice(&[0x1b, 0x20, if columns >= 48 { 0x00 } else { 0x01 }]);
            }
            _ => {
                out.extend_from_slice(&[0x1b, 0x4d, 0x00]); // Font A
                out.extend_from_slice(&[0x1b, 0x20, 0x00]);
            }
        }
    }

    // Default line spacing + center align
    out.extend_from_slice(&[0x1b, 0x32]);
    out.extend_from_slice(&[0x1b, 0x61, 0x01]);

    let max_logo_w = if paper_mm <= 58 { 192 } else { 256 };
    let logo_bytes = receipt_logo_bytes(&receipt.logo, max_logo_w);
    if !logo_bytes.is_empty() {
        out.extend_from_slice(&logo_bytes);
    }

    // Bold heading
    out.extend_from_slice(&[0x1b, 0x45, 0x01]);
    let heading = if receipt.heading.trim().is_empty() {
        "RECEIPT"
    } else {
        receipt.heading.as_str()
    };
    push_centered(&mut out, heading);
    out.extend_from_slice(&[0x1b, 0x45, 0x00]);

    for meta in receipt.meta.iter().take(12) {
        push_centered(&mut out, meta);
    }
    push_line(&mut out, "");

    // Left align rows
    out.extend_from_slice(&[0x1b, 0x61, 0x00]);
    let base_bold = font_style == "bold";
    let separator = "-".repeat(columns);
    for row in receipt.rows.iter().take(500) {
        if row.section_start {
            push_line(&mut out, &separator);
        }
        let emphasized = base_bold || (font_style == "medium" && row.emphasis);
        out.extend_from_slice(&[0x1b, 0x45, if emphasized { 1 } else { 0 }]);
        for formatted in format_receipt_row(&row.left, &row.right, columns) {
            push_line(&mut out, &formatted);
        }
        out.extend_from_slice(&[0x1b, 0x45, 0x00]);
    }

    for note in receipt.notes.iter().take(8) {
        push_line(&mut out, note);
    }
    push_line(&mut out, "");

    // Center align footer
    out.extend_from_slice(&[0x1b, 0x61, 0x01]);
    for footer in receipt.footer.iter().take(12) {
        push_centered(&mut out, footer);
    }
    out.extend_from_slice(&[0x1b, 0x61, 0x00]);
    out.extend_from_slice(&[0x1b, 0x45, 0x00]);
    out.extend_from_slice(&[0x1b, 0x20, 0x00]);

    // Feed beyond cutter + partial cut
    out.extend_from_slice(&[0x1b, 0x64, feed_lines]);
    if auto_cut {
        out.extend_from_slice(&[0x1d, 0x56, 0x01]);
    }
    Ok(out)
}

/// Converts RGBA8888 pixels (rendered on Android Canvas) into chunked `GS v 0` ESC/POS raster commands.
/// Uses 255-row chunks to avoid overflowing small printer buffers on 58mm/80mm heads.
pub fn rgba_to_escpos_raster_receipt(
    rgba: &[u8],
    width: u32,
    height: u32,
    threshold: u8,
    feed_lines: u32,
    auto_cut: bool,
) -> Result<Vec<u8>, PosError> {
    let expected_len = (width as usize)
        .checked_mul(height as usize)
        .and_then(|v| v.checked_mul(4))
        .ok_or_else(|| PosError::Validation("Ukuran gambar raster tidak valid.".to_string()))?;
    if rgba.len() < expected_len || width == 0 || height == 0 {
        return Err(PosError::Validation(
            "Buffer gambar raster tidak mencukupi.".to_string(),
        ));
    }

    let bytes_per_row = (width as usize).div_ceil(8);
    let chunk_rows = 255usize;
    let mut out = vec![0x1b, 0x40, 0x1b, 0x61, 0x01];

    let mut row_start = 0usize;
    while row_start < height as usize {
        let row_end = (row_start + chunk_rows).min(height as usize);
        let num_rows = row_end - row_start;
        out.extend_from_slice(&[
            0x1d,
            0x76,
            0x30,
            0x00,
            (bytes_per_row & 0xff) as u8,
            ((bytes_per_row >> 8) & 0xff) as u8,
            (num_rows & 0xff) as u8,
            ((num_rows >> 8) & 0xff) as u8,
        ]);

        let mut chunk = vec![0u8; bytes_per_row * num_rows];
        for r in 0..num_rows {
            let y = row_start + r;
            for x in 0..(width as usize) {
                let idx = (y * (width as usize) + x) * 4;
                let r_c = rgba[idx] as f32;
                let g_c = rgba[idx + 1] as f32;
                let b_c = rgba[idx + 2] as f32;
                let a_c = rgba[idx + 3];
                let lum = if a_c < 128 {
                    255.0
                } else {
                    0.299 * r_c + 0.587 * g_c + 0.114 * b_c
                };
                if lum < threshold as f32 {
                    chunk[r * bytes_per_row + (x >> 3)] |= 0x80 >> (x & 7);
                }
            }
        }
        out.extend_from_slice(&chunk);
        row_start = row_end;
    }

    out.extend_from_slice(&[0x1b, 0x64, feed_lines.clamp(2, 12) as u8]);
    if auto_cut {
        out.extend_from_slice(&[0x1d, 0x56, 0x01]);
    }
    Ok(out)
}

