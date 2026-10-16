package nl.janek.portfolio.media;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import nl.janek.portfolio.jobs.JobHandler;
import nl.janek.portfolio.jobs.JobQueue;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ImageStorage implements JobHandler {
  private final Path directory;
  private final MediaImageRepository images;
  private final JobQueue jobs;

  public ImageStorage(
      @Value("${media.storage.directory:./uploads}") String directory,
      MediaImageRepository images,
      JobQueue jobs) {
    this.directory = Path.of(directory).toAbsolutePath().normalize();
    this.images = images;
    this.jobs = jobs;
  }

  @Transactional
  public MediaImage upload(MultipartFile file, String alt, String altNl) {
    try {
      return upload(file.getInputStream(), file.getSize(), alt, altNl);
    } catch (IOException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The image could not be read.");
    }
  }

  // Takes ownership of the stream; also used by the development sample seeder.
  @Transactional
  public MediaImage upload(InputStream source, long size, String alt, String altNl) {
    var createdFiles = new ArrayList<Path>();
    boolean validated = false;
    try (source) {
      if (size <= 0
          || size > 5 * 1024 * 1024
          || alt == null
          || alt.isBlank()
          || alt.length() > 300
          || (altNl != null && altNl.length() > 300)) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "Use a JPEG or PNG up to 5 MB and an image description up to 300 characters.");
      }
      byte[] bytes = source.readNBytes(5 * 1024 * 1024 + 1);
      if (bytes.length == 0 || bytes.length > 5 * 1024 * 1024) throw invalidImage();
      int width, height;
      // Validate format and dimensions now; full decoding/resizing happens in the job.
      try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
        var readers = ImageIO.getImageReaders(input);
        if (!readers.hasNext()) throw invalidImage();
        var reader = readers.next();
        try {
          reader.setInput(input);
          String format = reader.getFormatName();
          width = reader.getWidth(0);
          height = reader.getHeight(0);
          if (!("JPEG".equalsIgnoreCase(format) || "PNG".equalsIgnoreCase(format))
              || width < 1
              || height < 1
              || width > 10000
              || height > 10000
              || (long) width * height > 20000000) throw invalidImage();
        } finally {
          reader.dispose();
        }
      }
      validated = true;
      UUID id = UUID.randomUUID();
      Files.createDirectories(directory);
      var originalPath = sourcePath(id);
      createdFiles.add(originalPath);
      Files.write(originalPath, bytes);
      double scale = Math.min(1.0, 1920.0 / Math.max(width, height));
      var image =
          new MediaImage(
              id,
              alt,
              altNl,
              Math.max(1, (int) Math.round(width * scale)),
              Math.max(1, (int) Math.round(height * scale)));
      image.queued();
      images.saveAndFlush(image);
      jobs.enqueue(JobType.IMAGE_VARIANTS, id.toString());
      if (TransactionSynchronizationManager.isSynchronizationActive()) {
        TransactionSynchronizationManager.registerSynchronization(
            new TransactionSynchronization() {
              @Override
              public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) cleanup(createdFiles);
              }
            });
      }
      return image;
    } catch (IOException exception) {
      cleanup(createdFiles);
      throw new ResponseStatusException(
          validated ? HttpStatus.INTERNAL_SERVER_ERROR : HttpStatus.BAD_REQUEST,
          validated ? "The image could not be stored." : "The image could not be processed.");
    } catch (RuntimeException exception) {
      cleanup(createdFiles);
      throw exception;
    }
  }

  @Override
  public JobType type() {
    return JobType.IMAGE_VARIANTS;
  }

  @Override
  public void execute(String target) {
    process(UUID.fromString(target));
  }

  @Transactional
  public void process(UUID id) {
    var image = images.findForUpdate(id).orElse(null);
    if (image == null) return;
    if (image.isReady()) {
      removeSourceAfterCommit(id);
      return;
    }
    var written = new ArrayList<Path>();
    try {
      var original = ImageIO.read(sourcePath(id).toFile());
      if (original == null) throw new IOException("Invalid image data");
      write(resize(original, 1920), path(id, "full"), written);
      write(resize(original, 1280), path(id, "medium"), written);
      write(resize(original, 640), path(id, "thumbnail"), written);
      image.ready();
      images.saveAndFlush(image);
      removeSourceAfterCommit(id);
    } catch (IOException error) {
      cleanup(written);
      throw new IllegalStateException("Image processing failed", error);
    } catch (RuntimeException error) {
      cleanup(written);
      throw error;
    }
  }

  @Override
  public void failed(String target) {
    images
        .findById(UUID.fromString(target))
        .ifPresent(
            image -> {
              image.failed();
              images.saveAndFlush(image);
            });
  }

  @Override
  public void retrying(String target) {
    var image =
        images
            .findForUpdate(UUID.fromString(target))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (image.isReady()) throw new ResponseStatusException(HttpStatus.CONFLICT);
    image.queued();
    images.saveAndFlush(image);
  }

  private Path sourcePath(UUID id) {
    return directory.resolve(id + ".source");
  }

  private void removeSourceAfterCommit(UUID id) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      cleanup(List.of(sourcePath(id)));
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            cleanup(List.of(sourcePath(id)));
          }
        });
  }

  // Recover originals left behind by a crash after commit, without removing
  // sources needed by pending/failed jobs. Orphan files have a 24-hour grace period.
  @Scheduled(fixedDelay = 86400000, initialDelay = 86400000)
  public void cleanSources() throws IOException {
    if (!Files.isDirectory(directory)) return;
    try (var files = Files.list(directory)) {
      for (var file :
          files.filter(p -> p.getFileName().toString().endsWith(".source")).limit(500).toList()) {
        if (Files.getLastModifiedTime(file)
            .toInstant()
            .isAfter(Instant.now().minus(Duration.ofDays(1)))) continue;
        var name = file.getFileName().toString();
        UUID id;
        try {
          id = UUID.fromString(name.substring(0, name.length() - 7));
        } catch (IllegalArgumentException ignored) {
          continue;
        }
        var image = images.findById(id);
        if (image.isEmpty() || image.get().isReady()) cleanup(List.of(file));
      }
    }
  }

  private BufferedImage resize(BufferedImage input, int bound) {
    double scale = Math.min(1.0, (double) bound / Math.max(input.getWidth(), input.getHeight()));
    int width = Math.max(1, (int) Math.round(input.getWidth() * scale));
    int height = Math.max(1, (int) Math.round(input.getHeight() * scale));
    // Large reductions need several passes to preserve fine edges rather than aliasing them.
    BufferedImage current = input;
    while (current.getWidth() > width * 2 || current.getHeight() > height * 2) {
      current =
          drawResized(
              current,
              Math.max(width, current.getWidth() / 2),
              Math.max(height, current.getHeight() / 2));
    }
    return drawResized(current, width, height);
  }

  private BufferedImage drawResized(BufferedImage input, int width, int height) {
    var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var graphics = output.createGraphics();
    try {
      graphics.setColor(Color.WHITE);
      graphics.fillRect(0, 0, width, height);
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      graphics.drawImage(input, 0, 0, width, height, null);
    } finally {
      graphics.dispose();
    }
    return output;
  }

  private void write(BufferedImage image, Path path, List<Path> createdFiles) throws IOException {
    createdFiles.add(path);
    var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    try (var output = ImageIO.createImageOutputStream(path.toFile())) {
      writer.setOutput(output);
      var parameters = writer.getDefaultWriteParam();
      parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      parameters.setCompressionQuality(0.92f);
      writer.write(null, new javax.imageio.IIOImage(image, null, null), parameters);
    } finally {
      writer.dispose();
    }
  }

  public Resource resource(UUID id, String variant) {
    if (!List.of("full", "medium", "thumbnail").contains(variant))
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    if (images.findById(id).filter(MediaImage::isReady).isEmpty())
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var resource = new FileSystemResource(path(id, variant));
    if (!resource.isReadable()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return resource;
  }

  private Path path(UUID id, String variant) {
    return directory.resolve(id + "-" + variant + ".jpg");
  }

  private ResponseStatusException invalidImage() {
    return new ResponseStatusException(
        HttpStatus.BAD_REQUEST, "Use a JPEG or PNG with at most 20 million pixels.");
  }

  private void cleanup(List<Path> paths) {
    for (Path path : paths) {
      try {
        Files.deleteIfExists(path);
      } catch (IOException ignored) {
        /* Do not hide the original failure. */
      }
    }
  }
}
