package com.niccher.knowoffline;

import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class FeatureCapabilitiesTest {

    @Test
    public void testReasoningParserCompleteBlock() {
        String raw = "<think>First consider 2 + 2 = 4.</think>\nThe answer is 4.";
        ReasoningParser.ParsedResponse parsed = ReasoningParser.parse(raw);

        Assert.assertTrue(parsed.hasThinking());
        Assert.assertFalse(parsed.isThinkingInProgress);
        Assert.assertEquals("First consider 2 + 2 = 4.", parsed.thinkingText);
        Assert.assertEquals("The answer is 4.", parsed.answerText);
        Assert.assertEquals("The answer is 4.", ReasoningParser.stripThinking(raw));
    }

    @Test
    public void testReasoningParserStreamingInProgress() {
        String partial = "<think>Step 1: analyze the prompt";
        ReasoningParser.ParsedResponse parsed = ReasoningParser.parse(partial);

        Assert.assertTrue(parsed.hasThinking());
        Assert.assertTrue(parsed.isThinkingInProgress);
        Assert.assertEquals("Step 1: analyze the prompt", parsed.thinkingText);
        Assert.assertEquals("", parsed.answerText);
    }

    @Test
    public void testReasoningParserPlainResponse() {
        String plain = "Hello! How can I help you today?";
        ReasoningParser.ParsedResponse parsed = ReasoningParser.parse(plain);

        Assert.assertFalse(parsed.hasThinking());
        Assert.assertFalse(parsed.isThinkingInProgress);
        Assert.assertNull(parsed.thinkingText);
        Assert.assertEquals(plain, parsed.answerText);
    }

    @Test
    public void testMultiTurnPromptFormattingChatMLStripsThinkTags() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage("My name is Alice.", ChatMessage.TYPE_USER, 1000L),
                new ChatMessage("<think>Remember Alice.</think>Nice to meet you, Alice!", ChatMessage.TYPE_AI, 2000L)
        );

        String prompt = LLMInferenceManager.formatConversationPrompt(
                "chatml", null, "Be concise.", history, "What is my name?", 6, 4096);

        Assert.assertTrue(prompt.contains("<|im_start|>system\nBe concise.<|im_end|>"));
        Assert.assertTrue(prompt.contains("<|im_start|>user\nMy name is Alice.<|im_end|>"));
        Assert.assertTrue(prompt.contains("<|im_start|>assistant\nNice to meet you, Alice!<|im_end|>"));
        Assert.assertFalse("Prior <think> blocks must be stripped from history", prompt.contains("Remember Alice."));
        Assert.assertTrue(prompt.endsWith("<|im_start|>user\nWhat is my name?<|im_end|>\n<|im_start|>assistant\n"));
    }

    @Test
    public void testMultiTurnPromptFormattingGemmaAndTurnWindow() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage("Turn 1 user", ChatMessage.TYPE_USER, 1000L),
                new ChatMessage("Turn 1 model", ChatMessage.TYPE_AI, 2000L),
                new ChatMessage("Turn 2 user", ChatMessage.TYPE_USER, 3000L),
                new ChatMessage("Turn 2 model", ChatMessage.TYPE_AI, 4000L)
        );

        // maxHistoryTurns = 1 should keep only Turn 2
        String prompt = LLMInferenceManager.formatConversationPrompt(
                "gemma", null, "System rule.", history, "Turn 3 user", 1, 4096);

        Assert.assertFalse(prompt.contains("Turn 1 user"));
        Assert.assertTrue(prompt.contains("<start_of_turn>user\nSystem rule.\n\nTurn 2 user<end_of_turn>"));
        Assert.assertTrue(prompt.contains("<start_of_turn>model\nTurn 2 model<end_of_turn>"));
        Assert.assertTrue(prompt.endsWith("<start_of_turn>user\nTurn 3 user<end_of_turn>\n<start_of_turn>model\n"));
    }

    @Test
    public void testGenerationConfigClamping() {
        GenerationConfig clamped = new GenerationConfig(5.0f, 500, 0.01f, 99999, "gpu", 50);
        Assert.assertEquals(1.5f, clamped.temperature, 0.001f);
        Assert.assertEquals(100, clamped.topK);
        Assert.assertEquals(0.1f, clamped.topP, 0.001f);
        Assert.assertEquals(4096, clamped.maxTokens);
        Assert.assertEquals(GenerationConfig.BACKEND_GPU, clamped.backend);
        Assert.assertEquals(12, clamped.contextTurns);
    }

    @Test
    public void testModelCatalogRamRequirements() {
        ModelInfo[] all = ModelInfo.all();
        Assert.assertTrue(all.length > 0);
        boolean found7B = false;
        for (ModelInfo m : all) {
            Assert.assertTrue("minRamGb should be positive for " + m.displayName, m.minRamGb >= 2);
            if (m.displayName.contains("7B")) {
                found7B = true;
                Assert.assertTrue(m.minRamGb >= 8);
            }
        }
        Assert.assertTrue(found7B);
    }

    @Test
    public void testDocumentTextExtractorTruncationAndPromptWrapping() throws IOException {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            big.append("Line ").append(i).append(" offline knowledge base.\n");
        }
        ByteArrayInputStream bais = new ByteArrayInputStream(big.toString().getBytes(StandardCharsets.UTF_8));
        DocumentTextExtractor.ExtractedDocument doc = DocumentTextExtractor.extractFromStream("notes.md", bais, 250);

        Assert.assertEquals("notes.md", doc.fileName);
        Assert.assertTrue(doc.wasTruncated);
        Assert.assertTrue(doc.content.length() <= 250);

        String prompt = DocumentTextExtractor.buildPromptWithDocument(doc, "Key takeaways?");
        Assert.assertTrue(prompt.contains("<document name=\"notes.md\" truncated=\"true\">"));
        Assert.assertTrue(prompt.contains("</document>"));
        Assert.assertTrue(prompt.endsWith("Key takeaways?"));
    }

    @Test(expected = IOException.class)
    public void testDocumentTextExtractorRejectsEmptyStream() throws IOException {
        ByteArrayInputStream empty = new ByteArrayInputStream("   \n\t ".getBytes(StandardCharsets.UTF_8));
        DocumentTextExtractor.extractFromStream("empty.txt", empty, 1000);
    }

    @Test
    public void testGenerationConfigTokenBudgetsScaleSafely() {
        GenerationConfig small = new GenerationConfig(0.7f, 40, 0.95f, 512, "DEFAULT", 6);
        Assert.assertTrue("Prompt budget must leave room for output at 512 tokens",
                small.getMaxPromptChars() < 512 * 2);
        Assert.assertTrue("Document budget must fit inside prompt budget at 512 tokens",
                small.getMaxDocumentChars() <= small.getMaxPromptChars());

        GenerationConfig large = new GenerationConfig(0.7f, 40, 0.95f, 4096, "DEFAULT", 6);
        Assert.assertTrue(large.getMaxPromptChars() > small.getMaxPromptChars());
        Assert.assertTrue(large.getMaxDocumentChars() > small.getMaxDocumentChars());
    }

    @Test
    public void testMarkdownPreservesAsterisksInsideInlineCode() {
        String input = "Use `int *p = a * b` for **bold** and *italic* text.";
        String html = com.niccher.knowoffline.adapters.ChatAdapter.formatMarkdownFromEscapedHtml(input);

        Assert.assertTrue("Inline code should not be corrupted by italic regex",
                html.contains("<tt><font color=\"#9CDCFE\">int *p = a * b</font></tt>"));
        Assert.assertTrue(html.contains("<b>bold</b>"));
        Assert.assertTrue(html.contains("<i>italic</i>"));
    }

    @Test
    public void testFindDownloadedFileIgnoresPartAndEmptyFiles() throws IOException {
        java.io.File tempDir = java.nio.file.Files.createTempDirectory("knowoffline_models").toFile();
        try {
            ModelInfo model = ModelInfo.all()[0]; // litert-community/Qwen2.5-0.5B-Instruct
            String slug = model.hfRepoId.replace("/", "_");

            // 1. Incomplete .part file must be ignored
            java.io.File partFile = new java.io.File(tempDir, slug + "_q8.task.part");
            java.nio.file.Files.write(partFile.toPath(), new byte[]{1, 2, 3, 4});
            Assert.assertNull("Incomplete .part download must not be reported as downloaded",
                    ModelInfo.findDownloadedFile(tempDir, model));

            // 2. Zero-byte file must be ignored
            java.io.File emptyFile = new java.io.File(tempDir, slug + "_q8.task");
            Assert.assertTrue(emptyFile.createNewFile());
            Assert.assertNull("Zero-byte file must not be reported as downloaded",
                    ModelInfo.findDownloadedFile(tempDir, model));

            // 3. Non-empty finalized file must be matched
            java.nio.file.Files.write(emptyFile.toPath(), new byte[]{10, 20, 30, 40});
            java.io.File found = ModelInfo.findDownloadedFile(tempDir, model);
            Assert.assertNotNull(found);
            Assert.assertEquals(emptyFile.getName(), found.getName());
        } finally {
            java.io.File[] children = tempDir.listFiles();
            if (children != null) {
                for (java.io.File f : children) f.delete();
            }
            tempDir.delete();
        }
    }

    @Test
    public void testImageDownsamplingSampleSizeCalculation() {
        Assert.assertEquals(1, MainActivity.calculateInSampleSize(400, 300, 512));
        Assert.assertEquals(1, MainActivity.calculateInSampleSize(512, 512, 512));
        Assert.assertEquals(2, MainActivity.calculateInSampleSize(1024, 768, 512));
        Assert.assertEquals(4, MainActivity.calculateInSampleSize(4000, 3000, 512));
    }
}
