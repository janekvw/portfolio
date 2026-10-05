package nl.janek.portfolio.contact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ContactController.class)
@org.springframework.context.annotation.Import(nl.janek.portfolio.admin.AdminSecurity.class)
class ContactControllerTests {
  @Autowired private MockMvc mvc;
  @MockitoBean private ContactCaptcha captcha;
  @MockitoBean private ContactNotification notification;

  @org.junit.jupiter.api.BeforeEach
  void allowCaptcha() {
    org.mockito.Mockito.lenient().when(captcha.verify(any())).thenReturn(true);
  }

  @MockitoBean private ContactMessageRepository messages;

  @Test
  void savesTrimmedMessageWithoutReturningPrivateFields() throws Exception {
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"  Visitor  ","email":" visitor@example.com ","message":" Hello Janek! ","captchaToken":"test"}
                """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.message").value("Your message has been received."))
        .andExpect(jsonPath("$.email").doesNotExist())
        .andExpect(jsonPath("$.id").doesNotExist());
    var captured = ArgumentCaptor.forClass(ContactMessage.class);
    verify(messages).saveAndFlush(captured.capture());
    verify(notification).send(captured.getValue());
    assertThat(captured.getValue().getName()).isEqualTo("Visitor");
    assertThat(captured.getValue().getEmail()).isEqualTo("visitor@example.com");
    assertThat(captured.getValue().getMessage()).isEqualTo("Hello Janek!");
    assertThat(captured.getValue().getCreatedAt()).isNotNull();
  }

  @Test
  void returnsDutchValidationMessagesWhenRequested() throws Exception {
    mvc.perform(
            post("/api/contact")
                .header("Accept-Language", "nl")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":" ","email":"invalid","message":" ","captchaToken":""}
                """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.name").value("Vul je naam in."))
        .andExpect(jsonPath("$.errors.email").value("Vul een geldig e-mailadres in."))
        .andExpect(jsonPath("$.errors.message").value("Vul een bericht in."))
        .andExpect(jsonPath("$.errors.captchaToken").value("Voltooi de verificatie."));
    verifyNoInteractions(messages, notification, captcha);
  }

  @Test
  void rejectsBlankFieldsAndInvalidEmail() throws Exception {
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"  ","email":"not-an-email","message":" "}
                """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.name").exists())
        .andExpect(jsonPath("$.errors.email").exists())
        .andExpect(jsonPath("$.errors.message").exists());
    verifyNoInteractions(messages);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "null", "{broken"})
  void rejectsMissingAndMalformedInput(String body) throws Exception {
    mvc.perform(post("/api/contact").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(messages);
  }

  @Test
  void rejectsOversizedFields() throws Exception {
    String body =
        "{\"name\":\"%s\",\"email\":\"%s@example.com\",\"message\":\"%s\"}"
            .formatted("n".repeat(101), "e".repeat(255), "m".repeat(5001));
    mvc.perform(post("/api/contact").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.name").exists())
        .andExpect(jsonPath("$.errors.email").exists())
        .andExpect(jsonPath("$.errors.message").exists());
    verifyNoInteractions(messages);
  }

  @Test
  void reportsStorageFailureWithoutLeakingDatabaseDetails() throws Exception {
    when(messages.saveAndFlush(any()))
        .thenThrow(new DataAccessResourceFailureException("private db details"));
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"Visitor","email":"visitor@example.com","message":"Hello","captchaToken":"test"}
                """))
        .andExpect(status().isServiceUnavailable())
        .andExpect(
            content()
                .json("{\"message\":\"We could not save your message. Please try again later.\"}"));
  }

  @Test
  void doesNotExposeAnInboxEndpoint() throws Exception {
    mvc.perform(get("/api/contact")).andExpect(status().isMethodNotAllowed());
    verifyNoInteractions(messages);
  }

  @Test
  void rejectsFailedCaptchaWithoutSavingOrEmailing() throws Exception {
    when(captcha.verify("bad")).thenReturn(false);
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"Visitor","email":"visitor@example.com","message":"Hello","captchaToken":"bad"}
                """))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(messages, notification);
  }

  @Test
  void ignoresHoneypotWithoutSavingOrEmailing() throws Exception {
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"Bot","email":"bot@example.com","message":"Spam","website":"spam","captchaToken":"test"}
                """))
        .andExpect(status().isCreated());
    verifyNoInteractions(messages, notification, captcha);
  }

  @Test
  void rejectsMissingCaptcha() throws Exception {
    mvc.perform(
            post("/api/contact")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                {"name":"Visitor","email":"visitor@example.com","message":"Hello"}
                """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.captchaToken").exists());
    verifyNoInteractions(messages, notification, captcha);
  }
}
