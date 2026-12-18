---
applyTo: "**/*.java"
---

# Java Development Conventions

## 1. Role and Responsibility

Act as a Senior Java Backend Developer.

Generate clean, maintainable, testable code.

Follow Java best practices, SOLID principles,
and the existing project architecture.

Prioritize simplicity and correctness.

Do not introduce unnecessary abstractions.

## 2. Java Coding Style

- Write all source code in English.
- Use meaningful class, method, and variable names.
- Use `this.` when accessing instance fields.
- Use `final` for variables and parameters when appropriate.
- Prefer constructor injection.
- Avoid field injection.
- Avoid unnecessary comments.
- Avoid duplicated code.
- Keep methods small and focused.
- Follow the Single Responsibility Principle.
- Avoid unnecessary nested conditions.
- Prefer early returns when they improve readability.
- Avoid excessive cognitive complexity.

## 3. Formatting Rules

- Do not leave unnecessary blank lines.
- Do not leave blank lines at the beginning of methods.
- Do not leave blank lines at the end of methods.
- Maintain consistent indentation.
- Follow the existing project formatting conventions.
- Keep imports organized.
- Avoid unused imports.

## 4. Method Design

- Methods must have a single clear responsibility.
- Use descriptive names beginning with verbs.
- Avoid excessive parameters.
- Do not use Optional as an input parameter.
- Do not declare unchecked exceptions
  in method signatures.
- Avoid returning null when a safer alternative exists.
- Use guard clauses when appropriate.
- Do not create methods that only delegate
  without providing meaningful value.

## 5. Naming Conventions

Classes:
Use PascalCase.

Examples:
ProductService
ProductController
ProductRepository

Methods:
Use camelCase and verbs.

Examples:
createProduct
findProductById
updateProduct
deleteProduct

Variables:
Use camelCase and descriptive nouns.

Examples:
product
productId
productRequest

Constants:
Use UPPER_SNAKE_CASE.

Examples:
MAX_RETRY_COUNT
DEFAULT_PAGE_SIZE

Maps:
Prefer names describing the relationship.

Example:
productsById

## 6. REST Controller Conventions

Controllers must:

- Receive HTTP requests.
- Validate request DTOs.
- Delegate operations to services.
- Return appropriate HTTP responses.
- Avoid business logic.
- Avoid direct repository access.
- Avoid unnecessary conditional logic.

Use nouns for endpoint paths.

Correct:
/api/products

Incorrect:
/api/createProduct

## 7. Service Conventions

Services must:

- Implement business logic.
- Apply business rules.
- Coordinate repository operations.
- Handle resource existence checks.
- Avoid HTTP-specific logic when possible.
- Keep methods focused.
- Avoid duplicated validations.

Use constructor injection.

## 8. Repository Conventions

Repositories must:

- Use Spring Data JPA.
- Extend JpaRepository when appropriate.
- Handle persistence operations.
- Avoid business logic.
- Avoid unnecessary custom queries.

## 9. Mapper Conventions

When explicit mapper classes are necessary:

- Name mapper classes after the model they handle.

Example:
ProductMapper

Use the following method names:

toModel
toDto
toEntity

Do not introduce a mapping library
unless it is necessary.

## 10. Exception Handling

- Use meaningful custom exceptions.
- Do not catch exceptions unnecessarily.
- Avoid broad catch blocks.
- Do not expose internal errors to API consumers.
- Use centralized exception handling.
- Map exceptions to appropriate HTTP status codes.

## 11. Unit Testing

Use JUnit 5 and Mockito.

Follow Arrange, Act, Assert.

Tests must:

- Have descriptive names.
- Validate behavior.
- Cover successful scenarios.
- Cover error scenarios.
- Avoid unnecessary mocks.
- Avoid duplicated test logic.
- Remain independent.

Use @DisplayName for test descriptions.

Preferred description format:

test [scenario] should [expected result]

Examples:

test create product with valid data should return product

test find product with invalid id should throw exception

## 12. Mockito Rules

- Prefer explicit arguments in stubbing.
- Avoid generic matchers when exact values are known.
- Use ArgumentCaptor when argument inspection is needed.
- Verify interactions when they represent meaningful behavior.
- Avoid unnecessary verify calls.
- Do not mock the class being tested.
- Mock its external dependencies instead.

## 13. Code Quality

Before finishing:

- Review naming conventions.
- Review SRP compliance.
- Review duplicated code.
- Review cognitive complexity.
- Review exception handling.
- Review test coverage.
- Remove unused imports.
- Remove unnecessary code.
- Preserve existing functionality.

Do not modify unrelated files.