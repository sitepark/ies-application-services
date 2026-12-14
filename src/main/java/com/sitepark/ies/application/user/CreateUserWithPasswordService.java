package com.sitepark.ies.application.user;

import com.sitepark.ies.security.core.domain.value.PasswordRuleViolation;
import com.sitepark.ies.security.core.domain.value.PasswordRules;
import com.sitepark.ies.security.core.usecase.password.GetPasswordRulesUseCase;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordRequest;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordResult;
import com.sitepark.ies.security.core.usecase.password.SetUserPasswordUseCase;
import com.sitepark.ies.userrepository.core.domain.exception.PasswordRejectedException;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Application Service that orchestrates User creation across multiple bounded contexts.
 *
 * <p>This service coordinates operations between userrepository-core and security-core, allowing
 * controllers to perform complex multi-step user creation operations without knowing about multiple
 * bounded contexts.
 *
 * <p><b>Responsibilities:</b>
 *
 * <ul>
 *   <li>Check the password against the password rules (if provided)
 *   <li>Create user in userrepository-core
 *   <li>Set password in security-core (if provided)
 *   <li>Manage transactional boundaries across contexts
 * </ul>
 */
public final class CreateUserWithPasswordService {

  private static final Logger LOGGER = LogManager.getLogger();

  private final CreateUserService createUserService;
  private final SetUserPasswordUseCase setUserPasswordUseCase;
  private final GetPasswordRulesUseCase getPasswordRulesUseCase;

  @Inject
  CreateUserWithPasswordService(
      CreateUserService createUserService,
      SetUserPasswordUseCase setUserPasswordUseCase,
      GetPasswordRulesUseCase getPasswordRulesUseCase) {
    this.createUserService = createUserService;
    this.setUserPasswordUseCase = setUserPasswordUseCase;
    this.getPasswordRulesUseCase = getPasswordRulesUseCase;
  }

  /**
   * Creates a new user with optional password and roles.
   *
   * <p>This is a convenience method that orchestrates:
   *
   * <ol>
   *   <li>Password check against the password rules (security-core) - if password provided
   *   <li>User creation (userrepository-core)
   *   <li>Password setting (security-core) - if password provided
   *   <li>Role assignment (userrepository-core) - handled by CreateUserUseCase
   * </ol>
   *
   * @param request contains user data, optional password, and role identifiers
   * @return the created user's ID
   * @throws com.sitepark.ies.sharedkernel.security.AccessDeniedException if user creation is not
   *     allowed
   * @throws com.sitepark.ies.userrepository.core.domain.exception.LoginAlreadyExistsException if
   *     login already exists
   * @throws com.sitepark.ies.sharedkernel.anchor.AnchorAlreadyExistsException if anchor already
   *     exists
   * @throws PasswordRejectedException if the password breaks password rules; no user is created
   */
  public String createUserWithPassword(CreateUserWithPasswordRequest request) {

    if (LOGGER.isDebugEnabled()) {
      LOGGER.debug(
          "Creating user with login '{}' and {} roles",
          request.user().login(),
          request.roleIdentifiers().size());
    }

    String password = request.password();
    boolean hasPassword = password != null && !password.isBlank();

    // checked before the user is created, so a rejected password leaves no user without password
    if (hasPassword) {
      this.checkPasswordRules(Objects.requireNonNull(password), request.user().login());
    }

    String userId =
        this.createUserService.createUser(
            CreateUserServiceRequest.builder()
                .createUserRequest(
                    com.sitepark.ies.userrepository.core.usecase.user.CreateUserRequest.builder()
                        .user(request.user())
                        .roleIdentifiers(b -> b.identifiers(request.roleIdentifiers()))
                        .build())
                .labelIdentifiers(b -> b.identifiers(request.labelIdentifiers()))
                .auditParentId(request.auditParentId())
                .build());

    if (hasPassword) {
      this.setPassword(userId, Objects.requireNonNull(password));
    }

    if (LOGGER.isInfoEnabled()) {
      LOGGER.info("Successfully created user '{}' with login '{}'", userId, request.user().login());
    }

    return userId;
  }

  private void checkPasswordRules(String password, String login) {
    checkPasswordRules(this.getPasswordRulesUseCase.getPasswordRules(), password, login);
  }

  private static void checkPasswordRules(PasswordRules rules, String password, String login) {
    List<PasswordRuleViolation> violations = rules.findViolations(password, login);
    if (!violations.isEmpty()) {
      throw rejected(violations);
    }
  }

  private void setPassword(String userId, String password) {
    if (LOGGER.isDebugEnabled()) {
      LOGGER.debug("Setting password for user '{}'", userId);
    }
    SetUserPasswordRequest setPasswordRequest =
        SetUserPasswordRequest.builder().userId(userId).newPassword(password).build();
    SetUserPasswordResult result = this.setUserPasswordUseCase.setUserPassword(setPasswordRequest);
    // the rules were checked before; they can only differ if they changed in between
    if (result
        instanceof
        SetUserPasswordResult.NewPasswordRejected(List<PasswordRuleViolation> violations)) {
      throw rejected(violations);
    }
  }

  private static PasswordRejectedException rejected(List<PasswordRuleViolation> violations) {
    List<String> names = new ArrayList<>(violations.size());
    for (PasswordRuleViolation violation : violations) {
      names.add(violation.name());
    }
    return new PasswordRejectedException(names);
  }
}
