package nl.janek.portfolio.media;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ImageStorage {
  private final Path directory;
  private final MediaImageRepository images;

  public ImageStorage(
      @Value("${media.storage.directory:./uploads}") String directory,
      MediaImageRepository images) {
    this.directory = Path.of(directory).toAbsolutePath().normalize();
    this.images = images;
  }

  public MediaImage upload(MultipartFile file, String alt, String altNl) {
    try {
      return upload(file.getInputStream(), file.getSize(), alt, altNl);
    } catch (IOException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The image could not be read.");
    }
  }

  // Takes ownership of the stream; also used by the development sample seeder.
  public MediaImage upload(InputStream source, long size, String alt, String altNl) {
    var createdFiles = new ArrayList<Path>();
    boolean decoded = false;
    try (source;
        var input = ImageIO.createImageInputStream(source)) {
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
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw invalidImage();
      var reader = readers.next();
      BufferedImage original;
      try {
        reader.setInput(input);
        String format = reader.getFormatName();
        int width = reader.getWidth(0), height = reader.getHeight(0);
        if (!("JPEG".equalsIgnoreCase(format) || "PNG".equalsIgnoreCase(format))
            || width < 1
            || height < 1
            || width > 10000
            || height > 10000
            || (long) width * height > 20000000) throw invalidImage();
        original = reader.read(0);
      } finally {
        reader.dispose();
      }
      decoded = true;
      UUID id = UUID.randomUUID();
      Files.createDirectories(directory);
      BufferedImage full = resize(original, 1920);
      write(full, path(id, "full"), createdFiles);
      write(resize(original, 1280), path(id, "medium"), createdFiles);
      write(resize(original, 640), path(id, "thumbnail"), createdFiles);
      return images.saveAndFlush(new MediaImage(id, alt, altNl, full.getWidth(), full.getHeight()));
    } catch (IOException exception) {
      cleanup(createdFiles);
      throw new ResponseStatusException(
          decoded ? HttpStatus.INTERNAL_SERVER_ERROR : HttpStatus.BAD_REQUEST,
          decoded ? "The image could not be stored." : "The image could not be processed.");
    } catch (RuntimeException exception) {
      cleanup(createdFiles);
      throw exception;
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
