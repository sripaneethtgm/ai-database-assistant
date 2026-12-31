# AI Database Assistant

**Ask a question in plain English and get an answer from MySQL without writing SQL.**

![Java 21](https://img.shields.io/badge/Java-21-1D4ED8) ![Spring Boot](https://img.shields.io/badge/Spring_Boot-REST_API-287A37) ![MySQL](https://img.shields.io/badge/MySQL-Database-036B84) ![Google Gemini](https://img.shields.io/badge/Google-Gemini-6441A5)

## A question the assistant can answer

> Which patients booked an appointment but never received a prescription?

**Sample result** · One patient matched in the demo database.

| First name | Last name |
| --- | --- |
| Michael | Brown |

To answer this question, the assistant checks every appointment for each patient. If a patient received a prescription on even one visit, the assistant leaves them out of the result.

<details>
<summary>See the SQL behind this example</summary>

```sql
SELECT p.first_name, p.last_name
FROM patients AS p
WHERE EXISTS (
    SELECT 1 FROM appointments AS a
    WHERE a.patient_id = p.patient_id
)
AND NOT EXISTS (
    SELECT 1
    FROM appointments AS a
    JOIN prescriptions AS rx ON rx.appointment_id = a.appointment_id
    WHERE a.patient_id = p.patient_id
);
```

The API returns the SQL alongside the results so a developer can review how the assistant answered the question. Gemini may generate different SQL on another run.

</details>

## What I built

- **A Spring Boot REST API** that uses Google Gemini to turn English questions into SQL and returns matching records from MySQL.
- **Automatic database discovery** that reads tables, columns and relationships at runtime. This replaced the first version’s fixed student database model.
- **Checks before execution** that reject unknown columns, unapproved joins and requests containing multiple SQL statements.
- **Automated tests** that cover individual components and the full workflow with Gemini and a separate MySQL test database.

## How the backend works

| Stage | What happens |
| --- | --- |
| Understand the question | Gemini classifies the question as clear, ambiguous or unsupported using the database structure. |
| Plan the query | Java checks that the proposed tables exist and connect through declared foreign keys. |
| Check the SQL | JSqlParser parses the generated query. The validator checks for a single SELECT statement and verifies columns and joins against the plan. |
| Return the answer | Spring JDBC runs the accepted query. The API returns the rows, SQL and validation status. |

## Test results

| Test suite | Last local run |
| --- | ---: |
| Standard Maven tests | **69 / 69 passed** |
| Live Gemini and MySQL tests | **10 / 12 passed** |

The two live failures involved a rejected join and a duplicated billing total. Live results can vary between runs.

<details>
<summary>What the two failures revealed</summary>

- **Joining through a shared identifier.** The validator rejected a direct join between admissions and appointments on `patient_id` because the plan did not approve that relationship.
- **Counting a bill more than once.** Two qualifying prescriptions caused a single 1,500 bill to contribute 3,000 to a department total. A query can pass structural validation and still produce an incorrect business result.

</details>

## Developer setup

<details>
<summary>Run the API and standard tests locally</summary>

Use JDK 21, MySQL with a populated sample schema and a Gemini API key. The Maven wrapper is included. Set `GOOGLE_API_KEY`, `DB_USERNAME` and `DB_PASSWORD` in the environment used to launch Maven. Use a read-only MySQL account for the application.

Create a local `src/main/resources/application.properties` file. Replace `healthcare_db` with your own sample database name if needed.

```properties
spring.application.name=ai-database-assistant
server.port=8081
spring.datasource.url=jdbc:mysql://localhost:3306/healthcare_db
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=none
```

Keep credentials out of version control. Questions and schema metadata are included in Gemini prompts. Use synthetic data and a schema you have permission to share.

From the project root in Windows Command Prompt, run

```bat
mvnw.cmd spring-boot:run
```

For macOS or Linux, use `./mvnw` in place of `mvnw.cmd`. The configuration above starts the API on port 8081.

## Testing

The default suite excludes tests tagged `integration`.

```bat
mvnw.cmd clean test
```

</details>

<details>
<summary>Run the live integration tests</summary>

**The test setup deletes and reseeds rows before each test.** Use a disposable `healthcare_test_db` with a separate `healthcare_test_user` account restricted to that database. These tests call Gemini and consume API quota.

Create the test tables before running the suite. The fixture in `IntegrationTestDataSetup.java` expects the healthcare schema with its original columns and foreign keys across admissions, appointments, billing, departments, doctors, insurance providers, medications, patients, prescriptions and rooms. If the schema already exists locally, copy only its structure into the empty test database.

Set `TEST_DB_PASSWORD` and `GOOGLE_API_KEY`. Configure `src/test/resources/application-test.properties` locally with

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/healthcare_test_db
spring.datasource.username=healthcare_test_user
spring.datasource.password=${TEST_DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=none
```

Confirm the test profile resolves to the disposable database before running

```bat
mvnw.cmd test -Pintegration-test
```

</details>
