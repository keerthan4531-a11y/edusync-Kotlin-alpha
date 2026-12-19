pub fn strip_html_tags(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut in_tag = false;
    for ch in input.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    out.trim().to_string()
}

pub fn sanitize_filename(name: &str) -> String {
    // Strip directory traversal components (both POSIX and Windows separators) first
    let basename = name
        .rsplit(['/', '\\'])
        .next()
        .unwrap_or(name);
    let cleaned: String = basename
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '.' || c == '-' || c == '_' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = cleaned.trim_matches('.');
    if trimmed.is_empty() {
        "file".to_string()
    } else {
        trimmed.chars().take(120).collect()
    }
}

pub fn clamp_text(input: &str, max_chars: usize) -> String {
    strip_html_tags(input).chars().take(max_chars).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn strips_html_and_clamps() {
        assert_eq!(strip_html_tags("<b>Hello</b> <script>x</script>"), "Hello x");
        assert_eq!(clamp_text("<p>abcdef</p>", 4), "abcd");
    }

    #[test]
    fn sanitizes_filenames_safely() {
        assert_eq!(sanitize_filename("../../evil file!.pdf"), "evil_file_.pdf");
        assert_eq!(sanitize_filename("..."), "file");
        assert_eq!(sanitize_filename(&"a".repeat(200)).len(), 120);
    }
}
