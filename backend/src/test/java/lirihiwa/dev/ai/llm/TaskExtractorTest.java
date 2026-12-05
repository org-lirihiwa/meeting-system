package lirihiwa.dev.ai.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class TaskExtractorTest {

    private final LlmClient llm = mock(LlmClient.class);
    private final TaskExtractor extractor = new TaskExtractor(llm, new ObjectMapper());

    private void llmReturns(String json) {
        when(llm.generateJson(anyString(), anyString())).thenReturn(json);
    }

    @Test
    void parsesTasksFromResponse() {
        llmReturns("""
                {"tasks":[{"assignee":"Иван","text":"переписать модуль","topic":"релиз",
                "territory":null,"deadline":"до пятницы","sourceIndex":1}]}
                """);

        List<ExtractedTask> tasks = extractor.extract(List.of("Диктор 1: начнём", "Диктор 1: Иван, перепиши модуль"));

        assertEquals(List.of(new ExtractedTask("Иван", "переписать модуль", "релиз", null, "до пятницы", 1)), tasks);
    }

    @Test
    void numbersTranscriptLinesInPrompt() {
        llmReturns("{\"tasks\":[]}");

        extractor.extract(List.of("Диктор 1: первая", "Диктор 2: вторая"));

        verify(llm).generateJson(anyString(), contains("[1] Диктор 2: вторая"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"tasks\":[]}", "{}", "{\"tasks\":null}"})
    void returnsEmptyListWhenThereAreNoTasks(String json) {
        llmReturns(json);

        assertTrue(extractor.extract(List.of("Диктор 1: привет")).isEmpty());
    }

    @Test
    void failsOnInvalidJson() {
        llmReturns("это не JSON");

        assertThrows(IllegalStateException.class, () -> extractor.extract(List.of("Диктор 1: привет")));
    }
}
