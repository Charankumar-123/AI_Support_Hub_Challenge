package com.supportplatform.ai.modules.studio.chunking;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentChunkerFactoryTest {

    private final DocumentChunkerFactory factory = new DocumentChunkerFactory(List.of(
            new FaqPairChunkingStrategy(),
            new SectionAwareChunkingStrategy()
    ));

    @Test
    void faqChunkerKeepsEachQuestionAndAnswerIntactWithHeading() {
        String faq = """
                Q: What are your business hours?
                A: We are open Monday through Friday from 9 AM to 6 PM UTC.

                Q: Do you offer international shipping?
                A: Yes, we ship to over 40 countries with tracked delivery.
                """;

        List<ChunkDraft> chunks = factory.chunkDocument("FAQ", "General FAQ", faq);

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).sectionHeading()).contains("What are your business hours?");
        assertThat(chunks.get(0).content()).contains("9 AM to 6 PM UTC");
        assertThat(chunks.get(1).sectionHeading()).contains("Do you offer international shipping?");
        assertThat(chunks.get(1).content()).contains("40 countries");
    }

    @Test
    void sectionAwareChunkerPreservesHeadingsAndAppliesOverlapOnLongSections() {
        StringBuilder longBody = new StringBuilder();
        for (int i = 1; i <= 25; i++) {
            longBody.append("Policy clause number ").append(i)
                    .append(" explains an important operational guarantee for every customer account. ");
        }
        String doc = "# Overview\nShort intro paragraph.\n\n## Detailed Terms\n" + longBody;

        List<ChunkDraft> chunks = factory.chunkDocument("POLICY_DOC", "Service Policy", doc);

        assertThat(chunks.size()).isGreaterThanOrEqualTo(3);
        assertThat(chunks.get(0).sectionHeading()).isEqualTo("Overview");
        assertThat(chunks.get(1).sectionHeading()).isEqualTo("Detailed Terms");
        assertThat(chunks.get(2).sectionHeading()).isEqualTo("Detailed Terms");
    }
}
