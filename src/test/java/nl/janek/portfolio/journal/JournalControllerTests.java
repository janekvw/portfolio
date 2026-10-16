package nl.janek.portfolio.journal;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nl.janek.portfolio.admin.AdminSecurity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(JournalController.class)
@Import(AdminSecurity.class)
class JournalControllerTests {
  @Autowired MockMvc mvc;
  @MockitoBean JournalRepository entries;
  @MockitoBean JournalRevisionRepository revisions;
  @MockitoBean nl.janek.portfolio.media.MediaImageRepository images;
  @MockitoBean JournalSearch search;
  @MockitoBean JournalDetailCache cache;

  @Test
  void publicListIsPaginatedAndOmitsArticleBodies() throws Exception {
    var entry = mock(JournalEntry.class);
    when(entry.getPublishedRevisionId()).thenReturn(null);
    when(entry.getId()).thenReturn(1L);
    when(entry.getSlug()).thenReturn("learning-spring");
    when(entry.getTitle()).thenReturn("Learning Spring");
    when(entry.getSummary()).thenReturn("Introduction");
    when(entry.getPublishedAt()).thenReturn(Instant.EPOCH);
    when(entry.snapshot())
        .thenReturn(
            new JournalEditRequest(
                "learning-spring",
                "Learning Spring",
                "Introduction",
                "Body",
                null,
                null,
                null,
                null,
                false));
    when(entries.findByPublishedTrue(any())).thenReturn(new PageImpl<>(List.of(entry)));
    mvc.perform(get("/api/journal"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].slug").value("learning-spring"))
        .andExpect(jsonPath("$.items[0].body").doesNotExist())
        .andExpect(jsonPath("$.totalElements").value(1));
    verify(entries)
        .findByPublishedTrue(argThat(page -> page.getPageSize() == 6 && page.getPageNumber() == 0));
  }

  @Test
  void hidesDraftsAndRejectsUnboundedPagination() throws Exception {
    when(entries.findBySlugAndPublishedTrue("draft")).thenReturn(Optional.empty());
    mvc.perform(get("/api/journal/draft")).andExpect(status().isNotFound());
    mvc.perform(get("/api/journal?size=1000")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/journal?page=-1")).andExpect(status().isBadRequest());
    verify(entries, never()).findByPublishedTrue(any());
  }

  @Test
  void choosesDutchContentWithEnglishFallback() throws Exception {
    var entry = mock(JournalEntry.class);
    when(entry.getPublishedRevisionId()).thenReturn(null);
    when(entry.getId()).thenReturn(1L);
    when(entry.getSlug()).thenReturn("learning-spring");
    when(entry.getTitle()).thenReturn("Learning Spring");
    when(entry.getTitleNl()).thenReturn("Spring leren");
    when(entry.getSummary()).thenReturn("English fallback");
    when(entry.getBody()).thenReturn("## English body");
    when(entry.getBodyNl()).thenReturn("## Nederlands verhaal");
    when(entry.snapshot())
        .thenReturn(
            new JournalEditRequest(
                "learning-spring",
                "Learning Spring",
                "English fallback",
                "## English body",
                "Spring leren",
                null,
                "## Nederlands verhaal",
                null,
                false));
    when(entries.findBySlugAndPublishedTrue("learning-spring")).thenReturn(Optional.of(entry));
    mvc.perform(get("/api/journal/learning-spring").header("Accept-Language", "nl"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Spring leren"))
        .andExpect(jsonPath("$.summary").value("English fallback"))
        .andExpect(jsonPath("$.body").value("## Nederlands verhaal"));
  }
}
