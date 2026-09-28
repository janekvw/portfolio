# Portfolio

A learning project using Java 21, Spring Boot, Vue 3, Vite, Bulma, and PostgreSQL.

For daily startup commands, see [STARTUP.md](STARTUP.md).

## Local development

Run commands from the repository root unless noted otherwise.

### Database

Start Docker Desktop, then start PostgreSQL in the background:

```powershell
docker compose up -d --wait
```

Docker Compose reads `compose.yaml`. The `db` service uses the official PostgreSQL
18 image. The named volume `postgres_data` keeps database files when the container
is recreated. Port 5432 is exposed only on this computer's loopback interface.

Local connection settings:

| Setting | Value |
| --- | --- |
| Host | `localhost` |
| Port | `5432` |
| Database | `portfolio` |
| Username | `portfolio` |
| Password | `portfolio_local` |

These credentials are for local development only. PostgreSQL uses the environment
variables to initialize an empty data volume; changing them later does not update
existing database users or passwords.

Open a SQL prompt:

```powershell
docker compose exec db psql -U portfolio -d portfolio
```

Try `SELECT current_database();` and use `\q` to exit.

Check status with `docker compose ps`. Stop the database with `docker compose stop`.
`docker compose down` removes the container and network but retains the volume.
Adding `--volumes` deletes the stored database data.

Spring connects to PostgreSQL and runs Flyway migrations on startup. The API reads
projects through Spring Data JPA and Hibernate. Flyway owns schema changes;
Hibernate validates the entity mappings rather than creating or altering tables.

### Migrations

SQL migrations live in `src/main/resources/db/migration/`. For example,
`V1__create_projects.sql` creates the projects table. The two underscores separate
the version from its description. Flyway records applied migrations in
`flyway_schema_history`, similar to Laravel's `migrations` table.

After a migration has run, add a new version for further changes instead of editing
the applied file. Flyway checks its checksum on later startups.

`application.properties` contains local database defaults. Override them with
`DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` environment variables when needed.
`DB_URL` is a JDBC URL, for example `jdbc:postgresql://localhost:5432/portfolio`.

### Backend

With the database running, in a terminal:

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

The API is available at http://localhost:8080/api/projects.
Get one project at `/api/projects/{id}`, using an ID from the list response.
An unknown ID returns HTTP 404; a nonnumeric ID returns HTTP 400.
The `dev` profile enables `DevelopmentProjectSeeder`. It inserts one sample project
only when the projects table is empty, preserving existing rows and edits.
If all projects are deleted, the next development startup seeds the table again.
Without the `dev` profile, the seeder does not run. Do not enable it in production.

Run backend tests with `mvn test`. Docker must be running: database integration
tests use a disposable PostgreSQL container via Testcontainers, separate from your
local database. Controller tests mock the repository and do not need a database.

### Frontend

In a second terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. Vite forwards `/api` requests to Spring on port 8080.
Click a project title to open `/projects/{id}`. Vue Router selects the page, and
the detail page fetches `/api/projects/{id}` from Spring. Unknown projects and
unrecognized page URLs display a not-found view.

### Project case studies

Migration `V2__add_project_case_study.sql` adds optional `challenge`, `approach`,
and `outcome` text columns. After Spring starts, refresh the projects table in
your database client and edit these fields on an existing row. Save your edits,
then refresh the project detail page. Empty or whitespace-only sections are hidden.
Text is displayed as plain text with line breaks preserved; HTML is not rendered.
The development seeder leaves these fields empty for you to write your own content.

### Frontend hosting

Production hosting must serve `index.html` for frontend routes such as
`/projects/1`, while keeping `/api` requests routed to Spring and serving static
assets normally. Vite already handles this frontend fallback in development.
Use `npm run build` to generate the frontend in `frontend/dist/`.
Stop either development server with Ctrl+C in its terminal.
