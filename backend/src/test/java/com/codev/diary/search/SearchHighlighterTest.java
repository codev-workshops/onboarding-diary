package com.codev.diary.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SearchHighlighterTest {

    @Test
    void toLikePatternEscapesBackslashPercentAndUnderscore() {
        assertThat(SearchHighlighter.toLikePattern("100%_\\Mix")).isEqualTo("%100\\%\\_\\\\mix%");
    }

    @Test
    void findHighlightsReturnsAllNonOverlappingCaseInsensitiveSpans() {
        String text = "Onboarding checklist: ONBOARDING guide for onboarding.";
        List<HighlightSpan> spans = SearchHighlighter.findHighlights(text, "onboarding");
        assertThat(spans)
                .containsExactly(
                        new HighlightSpan(0, 10),
                        new HighlightSpan(22, 32),
                        new HighlightSpan(43, 53));
        for (HighlightSpan span : spans) {
            assertThat(text.substring(span.start(), span.end())).isEqualToIgnoringCase("onboarding");
        }
    }

    @Test
    void findHighlightsHandlesNullEmptyAndLongerQuery() {
        assertThat(SearchHighlighter.findHighlights(null, "abc")).isEmpty();
        assertThat(SearchHighlighter.findHighlights("", "abc")).isEmpty();
        assertThat(SearchHighlighter.findHighlights("abc", null)).isEmpty();
        assertThat(SearchHighlighter.findHighlights("abc", "")).isEmpty();
        assertThat(SearchHighlighter.findHighlights("ab", "abcd")).isEmpty();
    }

    @Test
    void extractSnippetHandlesNullBlankAndShortText() {
        assertThat(SearchHighlighter.extractSnippet(null, "test")).isEmpty();
        assertThat(SearchHighlighter.extractSnippet("   \n\t  ", "test")).isEmpty();
        assertThat(SearchHighlighter.extractSnippet("Short\n  text\there", "text"))
                .isEqualTo("Short text here");
    }

    @Test
    void extractSnippetCentersAroundFirstMatchWithEllipses() {
        String prefix = "A".repeat(120) + " ";
        String suffix = " " + "B".repeat(120);
        String body = prefix + "NeedleMatch" + suffix;

        String snippet = SearchHighlighter.extractSnippet(body, "needlematch");
        assertThat(snippet).startsWith("…").endsWith("…");
        assertThat(snippet.length()).isLessThanOrEqualTo(SearchHighlighter.DEFAULT_SNIPPET_LENGTH + 2);

        List<HighlightSpan> spans = SearchHighlighter.findHighlights(snippet, "needlematch");
        assertThat(spans).hasSize(1);
        HighlightSpan span = spans.getFirst();
        assertThat(snippet.substring(span.start(), span.end())).isEqualTo("NeedleMatch");
    }

    @Test
    void extractSnippetAtStartAndEndOmitsUnneededEllipsis() {
        String atStart = "TargetTerm " + "x".repeat(200);
        String startSnippet = SearchHighlighter.extractSnippet(atStart, "targetterm");
        assertThat(startSnippet).startsWith("TargetTerm").endsWith("…");

        String atEnd = "y".repeat(200) + " TargetTerm";
        String endSnippet = SearchHighlighter.extractSnippet(atEnd, "targetterm");
        assertThat(endSnippet).startsWith("…").endsWith("TargetTerm");
    }

    @Test
    void extractSnippetTruncatesWhenNoMatchInBody() {
        String body = "z".repeat(200);
        String snippet = SearchHighlighter.extractSnippet(body, "absent");
        assertThat(snippet).endsWith("…").hasSize(SearchHighlighter.DEFAULT_SNIPPET_LENGTH);
        assertThat(SearchHighlighter.extractSnippet(body, "")).endsWith("…");
    }

    @Test
    void extractSnippetHandlesQueryLongerThanMaxLength() {
        String body = "prefix " + "q".repeat(30) + " suffix";
        String snippet = SearchHighlighter.extractSnippet(body, "q".repeat(25), 20);
        assertThat(snippet).startsWith("…").endsWith("…");
        assertThat(snippet).contains("q".repeat(20));

        String exactStart = "q".repeat(25);
        assertThat(SearchHighlighter.extractSnippet(exactStart, "q".repeat(25), 20))
                .isEqualTo("q".repeat(20) + "…");
    }
}
