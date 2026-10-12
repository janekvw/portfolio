package nl.janek.portfolio.journal;

import static org.mockito.Mockito.*;

import nl.janek.portfolio.media.ImageStorage;
import org.junit.jupiter.api.Test;

class DevelopmentJournalSeederTests {
  @Test
  void preservesExistingJournalAndDoesNotGenerateMoreUploadsOnRestart() throws Exception {
    var entries = mock(JournalRepository.class);
    var storage = mock(ImageStorage.class);
    when(entries.count()).thenReturn(1L);
    new DevelopmentJournalSeeder(entries, storage, mock(JournalWorkflow.class)).run();
    verify(entries, never()).saveAndFlush(any());
    verifyNoInteractions(storage);
  }
}
