package com.manageros.core.report;

/** Minimal Markdown → plain text conversion for copy/share. */
final class MarkdownText {

    private MarkdownText() {
    }

    static String toPlainText(String markdown) {
        StringBuilder out = new StringBuilder();
        for (String line : markdown.split("\n", -1)) {
            String l = line;
            if (l.startsWith("#")) {
                l = l.replaceFirst("^#+\\s*", "").toUpperCase(java.util.Locale.forLanguageTag("tr-TR"));
            } else if (l.startsWith("> ")) {
                l = l.substring(2);
            }
            l = l.replaceAll("\\*\\*(.+?)\\*\\*", "$1").replaceAll("(?<!\\*)\\*(?!\\*)(.+?)\\*", "$1")
                    .replaceAll("^\\s*[-*] ", "• ");
            out.append(l).append('\n');
        }
        return out.toString().trim() + "\n";
    }
}
