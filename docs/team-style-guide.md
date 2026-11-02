# Mini-SIEM Team Style and Implementation Guide

COSC 4319 Software Engineering  
Team: Actual Intelligence  
Sam Houston State University

## Purpose

This guide establishes a consistent writing, coding, and technical style for the Mini-SIEM project. Since different team members will contribute to different parts of the system, the goal is to keep the finished work understandable, consistent, and reasonably easy to maintain.

Every contributor should understand their work well enough to explain its purpose, major decisions, and basic operation to another teammate or the instructor.

## 1. Project Scope and Reference Documents

The project's User Requirements Specification (URS) and System Design Document establish what the Mini-SIEM must do and how it is intended to be implemented.

- The URS defines required features, expected behavior, limitations, and acceptance criteria.
- The System Design defines the selected architecture, technologies, components, database model, interfaces, and implementation approach.
- This style guide defines how we organize, write, and present our work. It does not introduce new requirements or override either specification.

Follow the approved requirements and design rather than inventing additional features. If an implementation decision conflicts with either document, discuss the conflict with the team before proceeding.

Required and desired features are different. Do not treat an optional feature as mandatory or omit a required feature without an approved change.

## 2. General Writing Style

Use direct, clear, and technically accurate language.

- Assume readers understand common programming and computer science concepts, but explain specialized concepts when necessary.
- Prefer simple words such as "use," "store," "check," "compare," and "update" when they communicate the same meaning as more formal alternatives.
- Use the same terminology consistently throughout the project.
- Keep sentences reasonably short and paragraphs focused on one main idea.
- Explain what something does, why it matters, and any important limitations.
- Avoid unnecessary introductions, repetition, exaggerated claims, and overly formal language.

Technical terms such as authentication, normalization, concurrency, foreign key, deadlock, TLS, and audit trail are appropriate when they describe actual project functionality.

Avoid marketing-style descriptions such as "enterprise-grade," "cutting-edge," "revolutionary," "best-in-class," or "highly sophisticated." The Mini-SIEM is a university capstone project, not a commercial security product.

Do not make claims that cannot be supported by the implementation, specifications, or testing results.

## 3. Terminology and Naming

Use consistent names for the system's main concepts.

- **Event:** A security record accepted and normalized by the system.
- **Alert:** A finding produced when a detection rule identifies suspicious activity.
- **Incident:** An investigation record that can group related alerts and evidence.
- **Source:** The system or category from which a security record originates.
- **Account context:** Information about an account, such as its status, department, or privileges.
- **Audit entry:** A stored record of an important user or administrative action.

Do not interchange these terms without a reason.

Keep established requirement and detection identifiers such as `FR-01`, `DET-03`, and `AC-08` unchanged.

When writing formal requirements, preserve the established meanings of "shall" (required), "should" (desired), and "may" (optional). Do not use these terms to silently change the approved scope.

Names in code, diagrams, tables, and documentation should be descriptive and consistent with the existing project.

## 4. Technical Complexity and Architecture

Prefer the simplest implementation that correctly satisfies the accepted requirements.

The approved technology stack consists of:

- React, TypeScript, and Vite for the frontend.
- Java 21 and Spring Boot for the backend.
- PostgreSQL for persistent storage.
- Flyway for database migrations.
- Docker Compose for reproducible deployment.
- JUnit and Spring integration tests for backend testing.
- Playwright for browser-based testing.

The system uses a three-tier modular monolith rather than a distributed collection of independent services.

Do not introduce unnecessary frameworks, additional databases, microservices, complex design patterns, machine learning, custom cryptography, or advanced infrastructure without a clear requirement and team agreement.

Use established language, framework, and database features where possible instead of implementing complicated custom alternatives.

A straightforward solution that the team understands is generally preferable to a more advanced solution with little practical benefit.

## 5. Coding and Implementation Style

Code should prioritize readability, correctness, and maintainability.

- Use descriptive class, function, method, variable, and file names.
- Keep methods reasonably focused on one responsibility.
- Prefer straightforward control flow over unnecessary abstraction.
- Avoid deeply nested logic when a simpler structure is practical.
- Use consistent indentation, formatting, and naming conventions within each language.
- Reuse existing project utilities and components rather than duplicating functionality.
- Handle invalid inputs and expected failures explicitly.
- Avoid leaving unused code, unnecessary dependencies, or large commented-out sections.

Comments should explain intent, assumptions, unusual behavior, or important decisions. Do not add comments that simply repeat what an obvious line of code already says.

Java classes should follow the existing package structure under `edu.shsu.minisiem`. Frontend code should follow the existing React project organization, including `api`, `components`, and `pages`.

Keep database access and backend business logic out of the React frontend. The browser communicates with the backend through the documented REST API.

When changing an interface or shared data structure, consider which other modules depend on it.

## 6. Database and Data Handling

Database work should follow the relational model established in the System Design.

Use clear table and column names. Define appropriate primary keys, foreign keys, constraints, and indexes. Relationships should have understandable purposes and support the required application behavior.

Use Flyway migrations to create or modify the PostgreSQL schema. Do not rely on manual database changes that other teammates cannot reproduce.

Preserve historical security events, audit information, and relationships according to the requirements. Handle concurrent updates through the documented transaction and version-control mechanisms.

Use synthetic or sanitized records for demonstrations and testing. Do not commit real credentials, private keys, sensitive personal information, or local database files to GitHub.

Avoid unnecessary database features or optimizations unless they solve an actual requirement or measured performance problem.

## 7. Frontend and Visual Design

The interface should be functional, consistent, and easy to understand.

- Use clear navigation and descriptive page headings.
- Keep forms, tables, filters, buttons, and status indicators consistent.
- Reuse shared React components where practical.
- Display meaningful errors and confirmation messages.
- Use severity labels alongside colors so important information does not depend on color alone.
- Keep the layout appropriate for a security monitoring dashboard without adding unnecessary visual effects.

Artwork, icons, diagrams, and interface mockups should have a clear purpose. Prefer a consistent visual style rather than unrelated design elements from different contributors.

The frontend should accurately represent saved application data and should not imply that incomplete or simulated functionality is fully implemented.

## 8. Testing and Verification

Testing should demonstrate that the implementation satisfies the approved requirements.

Use JUnit for appropriate Java unit tests, integration tests for backend and database interactions, and Playwright for important browser workflows.

Tests should focus on meaningful behavior, including:

- Normal and invalid inputs.
- Expected detection-rule results and threshold boundaries.
- Authentication and authorization.
- Event, alert, and incident workflows.
- Database integrity and concurrent updates.
- Backup and restore.
- Required performance and acceptance targets.

When practical, connect test cases to their corresponding requirement or detection IDs.

A test description should identify the input or starting condition, expected result, and actual outcome.

Do not claim that a feature has been tested, verified, completed, or meets a performance target unless there is supporting evidence.

## 9. Documentation, Diagrams, and Formatting

Documentation should help another teammate understand, run, test, or maintain the project.

Use Markdown for ordinary repository documentation unless another format is more appropriate.

Keep headings organized, examples relevant, and explanations reasonably concise. Use tables when they improve clarity rather than for decoration.

Diagrams should explain meaningful relationships, processes, or architecture. Avoid diagrams that add visual complexity without communicating useful information.

Use standard keyboard characters whenever practical:

- Use normal hyphens (-) instead of decorative dashes.
- Use straight quotation marks and apostrophes.
- Use `->` for textual arrows when appropriate.
- Avoid unusual Unicode symbols and invisible formatting characters.
- Preserve valid special characters when required by programming syntax, data formats, or established names.

Keep filenames and documentation links descriptive and consistent with the repository structure.

## 10. GitHub and Team Contributions

Use feature branches for changes rather than developing directly on `main`.

Prefer clear branch names and Conventional Commit messages, such as:

- `feat: implement failed login detection`
- `fix: correct event timestamp handling`
- `test: add incident workflow tests`
- `docs: update database setup instructions`

Use pull requests to merge completed work. Reviews are encouraged when useful, especially for changes affecting shared interfaces, database migrations, or security behavior, but are not required for every contribution.

Keep changes reasonably focused. If work is incomplete, document what remains rather than presenting it as finished.

Before merging, check that the files are in the correct directories, the changes do not unnecessarily affect unrelated modules, and available relevant tests pass.

## 11. Final Quality Checklist

Before submitting or merging a substantial contribution, consider the following:

- Does this work match the approved User Requirements and System Design?
- Can another team member understand what it does?
- Can the contributor explain the important technical decisions?
- Are the names, terminology, and formatting consistent?
- Is the implementation simpler than it needs to be, or unnecessarily complicated?
- Have expected failures and important edge cases been considered?
- Are relevant tests included, and are reported results accurate?
- Are diagrams, screenshots, and documentation consistent with the actual implementation?
- Does the contribution integrate with the existing project without introducing unnecessary dependencies?

## Final Principle

The goal is not to produce the most complicated or impressive-looking system. The goal is to produce a complete, functional, understandable Mini-SIEM that satisfies the approved requirements.

When two approaches are equally correct, prefer the one that is easier to explain, test, maintain, and integrate with the rest of the team's work.
