# Mini-SIEM - Software Installation Guide

Please install the following free software so you can work on the project. Use the normal/default installation settings unless noted otherwise.

## Software to install

1. **[GitHub Desktop](https://desktop.github.com/download/)**  
   For downloading the repository and managing code changes without Git commands.

2. **[Visual Studio Code](https://code.visualstudio.com/download)**  
   Code editor, especially for React/TypeScript.

3. **[IntelliJ IDEA](https://www.jetbrains.com/idea/download/)**  
   Java IDE. The free functionality is sufficient.

4. **[Eclipse Temurin JDK 21](https://adoptium.net/temurin/releases/?version=21)**  
   Required Java version. Choose **JDK 21**, not JRE.

5. **[Node.js 24 LTS + npm](https://nodejs.org/en/download)**  
   Choose Windows, **Node.js 24 LTS**, and the prebuilt Windows installer (`.msi`), not `fnm`. npm is included.

   **Important:** Select Node.js **24 LTS** rather than the site's default Node.js 26 option. Our team is standardizing on Node.js 24 for this project.

   ![Node.js download page showing the version selector and Windows MSI installer button](assets/software-installation-guide/nodejs-version-selection.png)

6. **[Docker Desktop](https://www.docker.com/products/docker-desktop/)**  
   Runs our application and PostgreSQL database. Use the WSL 2 backend on Windows.

7. **[DBeaver Community](https://dbeaver.io/download/)**  
   Graphical tool for viewing and working with PostgreSQL.

8. **[Git for Windows](https://gitforwindows.org/)** (if ur on Windows)
   Gives you Git Bash and OpenSSL for the repository's `.sh` setup/certificate scripts. GitHub Desktop alone does not install a separate Git Bash terminal for you.

9. **[Python 3](https://www.python.org/downloads/)** (important scripts like our acceptance tests and smoke checks)
   Required by `scripts/acceptance/` and the HTTPS smoke test. On Windows, the command may be `python`; on macOS/Linux, often `python3`. Interactive password-based benchmarks work better in PowerShell than Git Bash on some Windows laptops.

## Other recommendations

- **Browser:** Chrome, Edge, or another compatible browser will work.
- **VS Code extensions (recommended):** ESLint, Prettier, and Playwright Test. Install them from VS Code's Extensions tab (`Ctrl+Shift+X`).

You do **not** need to install PostgreSQL Server, Maven, React, Spring Boot, or Playwright separately. These will be handled by Docker or the project's dependencies when we set them up.

## After installation

Sign into GitHub Desktop and clone our Mini-SIEM repository. Then use [First-Time Setup: Whole App From Scratch](first-time-setup.md) for the exact commands, local Admin login bootstrap, frontend and HTTPS startup.

If any of these steps are hard to follow, please DM me (Erik Barbieri), or look up the steps in a browser or AI.
