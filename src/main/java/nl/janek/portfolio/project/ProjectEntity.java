package nl.janek.portfolio.project;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;
import nl.janek.portfolio.media.MediaImage;

@Entity
@Table(name = "projects")
public class ProjectEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String title;

  @Column(nullable = false, columnDefinition = "text")
  private String description;

  @Column(nullable = false, columnDefinition = "text[]")
  private String[] technologies;

  @Column(columnDefinition = "text")
  private String challenge;

  @Column(columnDefinition = "text")
  private String approach;

  @Column(columnDefinition = "text")
  private String outcome;

  @Column(name = "title_nl")
  private String titleNl;

  @Column(name = "description_nl", columnDefinition = "text")
  private String descriptionNl;

  @Column(name = "challenge_nl", columnDefinition = "text")
  private String challengeNl;

  @Column(name = "approach_nl", columnDefinition = "text")
  private String approachNl;

  @Column(name = "outcome_nl", columnDefinition = "text")
  private String outcomeNl;

  @ManyToMany
  @JoinTable(
      name = "project_images",
      joinColumns = @JoinColumn(name = "project_id"),
      inverseJoinColumns = @JoinColumn(name = "image_id"))
  @OrderColumn(name = "position")
  private List<MediaImage> images = new ArrayList<>();

  public List<MediaImage> getImages() {
    return images;
  }

  public void setImages(List<MediaImage> images) {
    this.images = new ArrayList<>(images);
  }

  public String getTitleNl() {
    return titleNl;
  }

  public String getDescriptionNl() {
    return descriptionNl;
  }

  public String getChallengeNl() {
    return challengeNl;
  }

  public String getApproachNl() {
    return approachNl;
  }

  public String getOutcomeNl() {
    return outcomeNl;
  }

  public void update(ProjectEditRequest request) {
    title = request.title().strip();
    description = request.description().strip();
    technologies = request.technologies().stream().map(String::strip).toArray(String[]::new);
    challenge = normalize(request.challenge());
    approach = normalize(request.approach());
    outcome = normalize(request.outcome());
    titleNl = normalize(request.titleNl());
    descriptionNl = normalize(request.descriptionNl());
    challengeNl = normalize(request.challengeNl());
    approachNl = normalize(request.approachNl());
    outcomeNl = normalize(request.outcomeNl());
  }

  private String normalize(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  // JPA needs a no-argument constructor to load entities from database rows.
  protected ProjectEntity() {}

  public ProjectEntity(String title, String description, List<String> technologies) {
    this.title = title;
    this.description = description;
    this.technologies = technologies.toArray(String[]::new);
  }

  public Long getId() {
    return id;
  }

  public String getTitle() {
    return title;
  }

  public String getDescription() {
    return description;
  }

  public List<String> getTechnologies() {
    return List.of(technologies);
  }

  public String getChallenge() {
    return challenge;
  }

  public String getApproach() {
    return approach;
  }

  public String getOutcome() {
    return outcome;
  }
}
