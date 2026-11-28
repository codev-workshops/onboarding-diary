package com.codev.onboardingdiary.report;

import com.lowagie.text.Font;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.FontSelector;
import com.lowagie.text.pdf.LayoutProcessor;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Embedded Unicode fonts for PDF reports: Noto Sans (Latin, Greek, Cyrillic) with Noto Sans Devanagari as
 * fallback, shaped by OpenPDF's LayoutProcessor so conjuncts and vowel signs render correctly.
 */
final class PdfFonts {

    /** Text style used by the report writer. */
    record Style(float size, boolean bold, Color color) {
    }

    private static final BaseFont SANS;
    private static final BaseFont SANS_BOLD;
    private static final BaseFont DEVANAGARI;
    private static final BaseFont DEVANAGARI_BOLD;

    static {
        LayoutProcessor.enable();
        SANS = load("NotoSans-Regular.ttf");
        SANS_BOLD = load("NotoSans-Bold.ttf");
        DEVANAGARI = load("NotoSansDevanagari-Regular.ttf");
        DEVANAGARI_BOLD = load("NotoSansDevanagari-Bold.ttf");
    }

    private PdfFonts() {
    }

    static BaseFont regular() {
        return SANS;
    }

    static Phrase phrase(String text, Style style) {
        Font primary = new Font(style.bold() ? SANS_BOLD : SANS, style.size(), Font.NORMAL, style.color());
        if (text == null || text.isEmpty()) {
            return new Phrase("", primary);
        }
        FontSelector selector = new FontSelector();
        selector.addFont(primary);
        selector.addFont(new Font(style.bold() ? DEVANAGARI_BOLD : DEVANAGARI, style.size(), Font.NORMAL, style.color()));
        Phrase phrase = selector.process(text);
        phrase.setFont(primary);
        return phrase;
    }

    /** LayoutProcessor needs a real file, so the bundled font is copied out of the classpath once. */
    private static BaseFont load(String name) {
        try (InputStream in = PdfFonts.class.getResourceAsStream("/fonts/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing font resource " + name);
            }
            Path file = Files.createTempFile("onboarding-diary-", "-" + name);
            file.toFile().deleteOnExit();
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            return BaseFont.createFont(file.toString(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
