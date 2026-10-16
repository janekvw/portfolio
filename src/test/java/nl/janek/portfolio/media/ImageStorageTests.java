package nl.janek.portfolio.media;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import nl.janek.portfolio.jobs.JobQueue;
import nl.janek.portfolio.jobs.JobType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class ImageStorageTests {
  @TempDir Path directory;
  private final MediaImageRepository images = mock(MediaImageRepository.class);
  private final JobQueue jobs = mock(JobQueue.class);

  private void process(ImageStorage storage, MediaImage image) {
    when(images.findForUpdate(image.getId())).thenReturn(Optional.of(image));
    when(images.findById(image.getId())).thenReturn(Optional.of(image));
    storage.process(image.getId());
  }

  private byte[] png(int width, int height) throws Exception {
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", bytes);
    return bytes.toByteArray();
  }

  @Test
  void createsCompressedResponsiveVariantsWithoutUsingTheOriginalFilename() throws Exception {
    when(images.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    var storage = new ImageStorage(directory.toString(), images, jobs);
    var result =
        storage.upload(
            new MockMultipartFile("file", "../../outside.png", "image/png", png(2400, 1200)),
            " Screenshot ",
            " Schermafbeelding ");
    assertThat(result.getProcessingStatus()).isEqualTo("QUEUED");
    verify(jobs).enqueue(JobType.IMAGE_VARIANTS, result.getId().toString());
    assertThat(Files.exists(directory.resolve(result.getId() + "-full.jpg"))).isFalse();
    process(storage, result);
    assertThat(result.isReady()).isTrue();
    assertThat(Files.exists(directory.resolve(result.getId() + ".source"))).isFalse();
    assertThat(result.getWidth()).isEqualTo(1920);
    assertThat(result.getHeight()).isEqualTo(960);
    assertThat(result.getAlt()).isEqualTo("Screenshot");
    assertThat(result.getMediumWidth()).isEqualTo(1280);
    assertThat(result.getThumbnailWidth()).isEqualTo(640);
    for (var variant : new String[] {"full", "medium", "thumbnail"}) {
      try (var input = storage.resource(result.getId(), variant).getInputStream()) {
        var image = ImageIO.read(input);
        assertThat(image.getWidth())
            .isEqualTo(variant.equals("full") ? 1920 : variant.equals("medium") ? 1280 : 640);
      }
    }
    assertThatThrownBy(() -> storage.resource(result.getId(), "../outside"))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void preservesFinePatternAsSmoothTonesWhenDownscaling() throws Exception {
    var pattern = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
    for (int x = 0; x < pattern.getWidth(); x++) {
      for (int y = 0; y < pattern.getHeight(); y++) pattern.setRGB(x, y, x % 2 == 0 ? 0xFFFFFF : 0);
    }
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(pattern, "png", bytes);
    when(images.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    var storage = new ImageStorage(directory.toString(), images, jobs);
    var result =
        storage.upload(
            new MockMultipartFile("file", "pattern.png", "image/png", bytes.toByteArray()),
            "Pattern",
            "");
    process(storage, result);
    try (var input = storage.resource(result.getId(), "thumbnail").getInputStream()) {
      var thumbnail = ImageIO.read(input);
      for (int x = 100; x < 300; x++)
        assertThat(thumbnail.getRGB(x, 100) & 255).isBetween(110, 145);
    }
  }

  @Test
  void rejectsSvgAndOversizedPixelDimensionsBeforeDecoding() throws Exception {
    var storage = new ImageStorage(directory.toString(), images, jobs);
    assertThatThrownBy(
            () ->
                storage.upload(
                    new MockMultipartFile("file", "image.png", "image/png", "<svg/>".getBytes()),
                    "Alt",
                    ""))
        .isInstanceOf(ResponseStatusException.class);
    byte[] image = png(1, 1);
    var buffer = ByteBuffer.wrap(image);
    buffer.putInt(16, 5000);
    buffer.putInt(20, 5000);
    var crc = new CRC32();
    crc.update(image, 12, 17);
    buffer.putInt(29, (int) crc.getValue());
    assertThatThrownBy(
            () ->
                storage.upload(
                    new MockMultipartFile("file", "large.png", "image/png", image), "Alt", ""))
        .isInstanceOf(ResponseStatusException.class);
    verifyNoInteractions(images);
  }

  @Test
  void reportsStorageFailuresAsServerErrorsRatherThanInvalidUploads() throws Exception {
    Path blockedDirectory = directory.resolve("not-a-directory");
    Files.writeString(blockedDirectory, "existing file");
    var storage = new ImageStorage(blockedDirectory.toString(), images, jobs);
    byte[] image = png(20, 10);
    assertThatThrownBy(
            () ->
                storage.upload(
                    new MockMultipartFile("file", "image.png", "image/png", image), "Alt", ""))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            failure -> assertThat(failure.getStatusCode().value()).isEqualTo(500));
    verifyNoInteractions(images);
  }

  @Test
  void removesWrittenFilesWhenSavingMetadataFails() throws Exception {
    when(images.saveAndFlush(any())).thenThrow(new IllegalStateException("Database unavailable"));
    var storage = new ImageStorage(directory.toString(), images, jobs);
    byte[] image = png(20, 10);
    assertThatThrownBy(
            () ->
                storage.upload(
                    new MockMultipartFile("file", "image.png", "image/png", image), "Alt", ""))
        .isInstanceOf(IllegalStateException.class);
    try (var files = Files.list(directory)) {
      assertThat(files.count()).isZero();
    }
  }
}
