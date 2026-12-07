package com.pythoncomputer.guide;

import com.pythoncomputer.lang.PyCompiler;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuideContentTest {

    @Test
    void testChaptersExistAndAreNonEmpty() {
        List<GuideContent.Chapter> chapters = GuideContent.chapters();
        assertFalse(chapters.isEmpty());
        for (GuideContent.Chapter ch : chapters) {
            assertFalse(ch.title().isBlank(), "Chapter title should not be blank");
            assertFalse(ch.body().isBlank(), "Chapter body should not be blank: " + ch.title());
        }
    }

    @Test
    void testAllManualCodeSnippetsCompile() {
        List<String> snippets = GuideContent.codeBlocks();
        assertFalse(snippets.isEmpty(), "Manual should contain Python code examples");
        for (int i = 0; i < snippets.size(); i++) {
            String code = snippets.get(i);
            final int idx = i;
            assertDoesNotThrow(() -> PyCompiler.compile("manual_" + idx + ".py", code),
                    "Snippet #" + idx + " failed to compile:\n" + code);
        }
    }
}
