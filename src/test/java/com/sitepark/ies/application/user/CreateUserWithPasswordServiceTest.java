package com.sitepark.ies.application.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sitepark.ies.security.core.domain.value.PasswordRuleViolation;
import com.sitepark.ies.security.core.domain.value.PasswordRules;
import com.sitepark.ies.security.core.usecase.password.GetPasswordRulesUseCase;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordRequest;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordResult;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordUseCase;
import com.sitepark.ies.userrepository.core.domain.entity.User;
import com.sitepark.ies.userrepository.core.domain.exception.PasswordRejectedException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CreateUserWithPasswordServiceTest {

  private CreateUserService createUserService;
  private SetUserPasswordUseCase setUserPasswordUseCase;
  private PasswordRules passwordRules;
  private CreateUserWithPasswordService service;

  @BeforeEach
  void setUp() {
    this.createUserService = mock();
    this.setUserPasswordUseCase = mock();
    this.passwordRules = mock();
    when(this.passwordRules.findViolations(anyString(), anyString())).thenReturn(List.of());
    GetPasswordRulesUseCase getPasswordRulesUseCase = mock();
    when(getPasswordRulesUseCase.getPasswordRules()).thenReturn(this.passwordRules);
    this.service =
        new CreateUserWithPasswordService(
            createUserService, setUserPasswordUseCase, getPasswordRulesUseCase);
  }

  private static CreateUserWithPasswordRequest requestWithPassword(String password) {
    return CreateUserWithPasswordRequest.builder()
        .user(User.builder().login("testuser").lastName("Test").build())
        .password(password)
        .roleIdentifiers(b -> b.id("1001"))
        .build();
  }

  private PasswordRejectedException rejectionOf(CreateUserWithPasswordRequest request) {
    return assertThrows(
        PasswordRejectedException.class, () -> this.service.createUserWithPassword(request));
  }

  private void rejectShortPassword() {
    when(this.passwordRules.findViolations("short", "testuser"))
        .thenReturn(List.of(PasswordRuleViolation.TOO_SHORT));
  }

  @Test
  void testCreateUserWithRejectedPasswordReportsViolations() {
    this.rejectShortPassword();

    PasswordRejectedException e = this.rejectionOf(requestWithPassword("short"));

    assertEquals(List.of("TOO_SHORT"), e.getViolations(), "Should report every broken rule");
  }

  @Test
  void testCreateUserWithRejectedPasswordCreatesNoUser() {
    this.rejectShortPassword();

    this.rejectionOf(requestWithPassword("short"));

    verify(createUserService, never()).createUser(any(CreateUserServiceRequest.class));
  }

  @Test
  void testCreateUserWithRejectedPasswordSetsNoPassword() {
    this.rejectShortPassword();

    this.rejectionOf(requestWithPassword("short"));

    verify(setUserPasswordUseCase, never()).setUserPassword(any(SetUserPasswordRequest.class));
  }

  @Test
  void testCreateUserWithPasswordRejectedWhenSettingIsReported() {
    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("123");
    when(setUserPasswordUseCase.setUserPassword(any(SetUserPasswordRequest.class)))
        .thenReturn(
            new SetUserPasswordResult.NewPasswordRejected(
                List.of(PasswordRuleViolation.TOO_FEW_DIGITS)));

    PasswordRejectedException e = this.rejectionOf(requestWithPassword("secret"));

    assertEquals(List.of("TOO_FEW_DIGITS"), e.getViolations(), "Should report every broken rule");
  }

  @Test
  void testCreateUserWithPasswordReturnsUserId() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("123");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder()
            .user(user)
            .password("secret123")
            .roleIdentifiers(b -> b.id("1001"))
            .build();

    String userId = service.createUserWithPassword(request);

    assertEquals("123", userId, "Should return the created user ID");
  }

  @Test
  void testCreateUserWithPasswordCallsCreateUserUseCase() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("123");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder()
            .user(user)
            .password("secret123")
            .roleIdentifiers(b -> b.id("1001"))
            .build();

    service.createUserWithPassword(request);

    verify(createUserService).createUser(any(CreateUserServiceRequest.class));
  }

  @Test
  void testCreateUserWithPasswordCallsSetPasswordUseCase() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("123");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder()
            .user(user)
            .password("secret123")
            .roleIdentifiers(b -> b.id("1001"))
            .build();

    service.createUserWithPassword(request);

    verify(setUserPasswordUseCase).setUserPassword(any(SetUserPasswordRequest.class));
  }

  @Test
  void testCreateUserWithoutPasswordReturnsUserId() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("456");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder().user(user).build();

    String userId = service.createUserWithPassword(request);

    assertEquals("456", userId, "Should return the created user ID");
  }

  @Test
  void testCreateUserWithoutPasswordDoesNotCallSetPassword() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("456");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder().user(user).build();

    service.createUserWithPassword(request);

    verify(setUserPasswordUseCase, never()).setUserPassword(any(SetUserPasswordRequest.class));
  }

  @Test
  void testCreateUserWithEmptyPasswordReturnsUserId() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("789");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder().user(user).password("").build();

    String userId = service.createUserWithPassword(request);

    assertEquals("789", userId, "Should return the created user ID");
  }

  @Test
  void testCreateUserWithEmptyPasswordDoesNotCallSetPassword() {

    User user = User.builder().login("testuser").lastName("Test").build();

    when(createUserService.createUser(any(CreateUserServiceRequest.class))).thenReturn("789");

    CreateUserWithPasswordRequest request =
        CreateUserWithPasswordRequest.builder().user(user).password("").build();

    service.createUserWithPassword(request);

    verify(setUserPasswordUseCase, never()).setUserPassword(any(SetUserPasswordRequest.class));
  }
}
