package nl.janek.portfolio.media;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import nl.janek.portfolio.jobs.BackgroundJobs;
import nl.janek.portfolio.jobs.JobQueue;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MediaController {
  private final ImageStorage storage;
  private final MediaImageRepository images;
  private final JobQueue jobs;
  private final BackgroundJobs worker;

  public MediaController(
      ImageStorage storage, MediaImageRepository images, JobQueue jobs, BackgroundJobs worker) {
    this.storage = storage;
    this.images = images;
    this.jobs = jobs;
    this.worker = worker;
  }

  @PostMapping(value = "/api/admin/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  public MediaImage upload(
      @RequestParam MultipartFile file,
      @RequestParam String alt,
      @RequestParam(required = false) String altNl) {
    return storage.upload(file, alt, altNl);
  }

  @GetMapping("/api/admin/images")
  public ImagePage index(@RequestParam(defaultValue = "0") int page) {
    if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result =
        images.findAll(PageRequest.of(page, 24, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
    return new ImagePage(result.getContent(), page, result.getTotalPages());
  }

  @GetMapping("/api/admin/images/{id}")
  public MediaImage status(@PathVariable UUID id) {
    return images.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @GetMapping("/api/admin/images/status")
  public List<MediaImage> statuses(@RequestParam List<UUID> ids) {
    if (ids.size() > 40) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return images.findAllById(ids);
  }

  @PostMapping("/api/admin/images/{id}/retry")
  public MediaImage retry(@PathVariable UUID id) {
    worker.retry(jobs.failedJob(JobType.IMAGE_VARIANTS, id.toString()));
    return status(id);
  }

  @GetMapping("/api/media/{id}/{variant}.jpg")
  public ResponseEntity<Resource> image(@PathVariable UUID id, @PathVariable String variant) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .cacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable())
        .body(storage.resource(id, variant));
  }

  @GetMapping("/api/media")
  public List<ImageResponse> metadata(@RequestParam List<UUID> ids, Locale locale) {
    if (ids.size() > 20) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return images.findAllById(ids).stream()
        .filter(MediaImage::isReady)
        .map(image -> ImageResponse.from(image, locale))
        .toList();
  }

  public record ImagePage(List<MediaImage> items, int page, int totalPages) {}
}
