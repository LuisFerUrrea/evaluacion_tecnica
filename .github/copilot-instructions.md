# GitHub Copilot Instructions - evaluacion_tecnica

## 1. Project Context

This repository contains a technical evaluation project
developed using Java, Spring Boot, Gradle, and H2 Database.

The application exposes REST APIs and follows a layered
MVC architecture.

Project name:
evaluacion_tecnica

Base package:
com.ias.evaluacion_tecnica

IMPORTANT:

- Work only within the existing project.
- Do not create another Spring Boot project.
- Do not migrate Gradle to Maven.
- Do not introduce Clean Architecture or Hexagonal Architecture.
- Do not create unnecessary modules.
- Preserve the existing project configuration.
- Implement only the requested functionality.

## 2. Technology Stack

Use the following technologies:

- Java 21.
- Spring Boot.
- Gradle.
- Spring Web.
- Spring Data JPA.
- H2 Database.
- Jakarta Bean Validation.
- JUnit 5.
- Mockito.

Preserve the existing Spring Boot and Gradle versions.

Do not introduce additional dependencies unless
they are necessary for the requested functionality.

## 3. Architecture Rules

Follow a layered MVC architecture.

Use the following package structure:

com.ias.evaluacion_tecnica

- controller
- service
- repository
- model
- dto
- exception

Responsibilities:

### Controller

- Expose REST endpoints.
- Receive HTTP requests.
- Validate request DTOs.
- Delegate business operations to services.
- Return appropriate HTTP responses.
- Do not implement business logic.

### Service

- Implement business logic.
- Apply business validations.
- Coordinate repository operations.
- Handle resource existence checks.
- Keep methods small and focused.

### Repository

- Use Spring Data JPA.
- Extend JpaRepository when appropriate.
- Handle database access.
- Avoid unnecessary custom queries.
- Do not implement business logic.

### Model

- Define JPA entities.
- Represent database tables.
- Use appropriate Java data types.
- Keep persistence models simple.

### DTO

- Define request and response objects.
- Avoid exposing JPA entities directly.
- Use Bean Validation for input validation.
- Prefer Java records when appropriate.

### Exception

- Define application-specific exceptions.
- Centralize HTTP exception handling.
- Return consistent error responses.

## 4. Java Coding Standards

All source code must be written in English.

This includes:

- Class names.
- Method names.
- Variable names.
- Package names.
- Test names.
- Technical identifiers.

Follow these conventions:

- Use PascalCase for classes.
- Use camelCase for methods and variables.
- Use UPPER_SNAKE_CASE for constants.
- Prefer meaningful and descriptive names.
- Follow the Single Responsibility Principle.
- Apply SOLID principles when appropriate.
- Avoid unnecessary abstractions.
- Avoid duplicated code.
- Keep methods small.
- Reduce cognitive complexity.
- Prefer constructor injection.
- Avoid field injection.
- Avoid unnecessary comments.
- Avoid broad exception handling.
- Avoid Optional.get() without validation.
- Use BigDecimal for monetary values.

Do not overengineer simple solutions.

## 5. Spring Boot Rules

- Use @RestController for REST controllers.
- Use @Service for business services.
- Use Spring Data JPA for persistence.
- Use constructor-based dependency injection.
- Use @Valid for request validation.
- Use @RestControllerAdvice for global exceptions.
- Return appropriate HTTP status codes.
- Keep controllers independent of repository details.
- Avoid exposing persistence entities through APIs.

Use the existing Spring Boot conventions.

## 6. Database Rules

Use H2 as an in-memory database.

Requirements:

- Configure the database through application.properties
  or application.yml.
- Use Spring Data JPA.
- Use Hibernate for entity mapping.
- Allow automatic table creation in local development.
- Enable the H2 console for local testing.
- Define primary keys using appropriate JPA annotations.
- Use meaningful table and column names.
- Do not introduce PostgreSQL or another database
  unless explicitly requested.

Avoid unnecessary database complexity.

## 7. REST API Standards

Follow REST conventions.

HTTP methods:

- POST for resource creation.
- GET for resource retrieval.
- PUT for resource updates.
- DELETE for resource deletion.

HTTP status codes:

- 200 OK for successful retrieval and updates.
- 201 Created for successful creation.
- 204 No Content for successful deletion.
- 400 Bad Request for invalid input.
- 404 Not Found for missing resources.
- 409 Conflict when applicable.
- 500 Internal Server Error for unexpected failures.

Use plural resource names.

Example:

/api/products

/api/products/{id}

Use request and response DTOs.

Do not expose internal implementation details
in API responses.

## 8. Validation Rules

Validate incoming requests.

Use Jakarta Bean Validation annotations
when appropriate.

Examples:

- @NotBlank
- @NotNull
- @Positive
- @PositiveOrZero
- @Size

Do not duplicate validations unnecessarily.

Validate business rules in the service layer
when they cannot be expressed through DTO annotations.

## 9. Exception Handling

Implement centralized exception handling.

Use @RestControllerAdvice.

Requirements:

- Handle resource-not-found exceptions.
- Handle request validation errors.
- Return appropriate HTTP status codes.
- Avoid exposing stack traces.
- Avoid exposing internal implementation details.
- Return consistent error response structures.

Do not catch exceptions unnecessarily.

## 10. Unit Testing Rules

Use JUnit 5 and Mockito.

Follow the Arrange, Act, Assert pattern.

Tests must:

- Have descriptive names in English.
- Validate expected behavior.
- Cover successful scenarios.
- Cover error scenarios.
- Cover important edge cases.
- Avoid unnecessary mocks.
- Avoid testing implementation details.
- Remain independent of external services.

Use @ExtendWith(MockitoExtension.class)
when appropriate.

Prefer focused unit tests for service logic.

Add controller or repository tests when needed.

Do not modify production logic only to make
tests pass without validating the requirements.

## 11. Gradle Rules

Use the existing Gradle configuration.

- Do not migrate to Maven.
- Do not replace build.gradle unnecessarily.
- Add only required dependencies.
- Preserve the existing Java version.
- Preserve the existing Spring Boot version.
- Use the Gradle Wrapper.

For Windows environments:

gradlew.bat clean build

gradlew.bat test

gradlew.bat bootRun

## 12. Documentation Rules

Maintain a README.md file.

Document:

- Application description.
- Technology stack.
- Project structure.
- Execution instructions.
- H2 database configuration.
- Available REST endpoints.
- Example requests and responses.
- Unit test execution.

Documentation can be written in Spanish.

Source code must remain in English.

## 13. Git Rules

Use Git for version control.

Branch names must:

- Be written in English.
- Use lowercase letters.
- Avoid spaces.

Commit messages must be written in English.

Prefer Conventional Commits.

Examples:

feat: implement product management

test: add product service tests

fix: handle product not found

docs: update readme

Do not create commits or push changes
unless explicitly requested.

## 14. GitHub Copilot Behavior

Before implementing a requested feature:

1. Analyze the requirement.
2. Inspect the existing project structure.
3. Identify the files that require changes.
4. Preserve existing functionality.
5. Avoid unnecessary modifications.

During implementation:

1. Follow the existing architecture.
2. Implement only requested functionality.
3. Keep code simple and maintainable.
4. Apply Java coding conventions.
5. Respect the Single Responsibility Principle.
6. Avoid unnecessary dependencies.

After implementation:

1. Review the generated code.
2. Check compilation errors.
3. Execute available unit tests.
4. Fix detected problems.
5. Verify the expected behavior.
6. Summarize the modified files.

Do not claim tests passed unless they
were actually executed successfully.

## 15. Final Verification

Before finishing any implementation:

- Verify the project compiles.
- Verify the requested functionality works.
- Verify MVC responsibilities are respected.
- Verify the database configuration.
- Verify exception handling.
- Verify input validation.
- Verify unit tests.
- Verify no unnecessary dependencies were added.
- Verify existing functionality was preserved.

Always prioritize correctness, simplicity,
maintainability, and compliance with requirements.