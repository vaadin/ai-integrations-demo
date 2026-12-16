# AI integrations demo

This is a Vaadin 25.4 and Spring Boot application. It shows how the Vaadin AI components work together with Spring AI
in a realistic business application: the back office of **Nordic Supply**, a fictional outdoor-equipment wholesaler.
It has two business cases, and each one has its own view:

- **Dashboard**: the user asks a question, and the AI creates a dashboard widget with a chart or a table.
- **Claims**: the AI fills in a claim form from a customer's message.

## Data

The dataset is part of the application, in `src/main/resources/data/nordic_supply`. It is generated and contains
thousands of customers, orders, products and shipments, with more than a year of history. At start-up, the application
loads it into an in-memory H2 database. This takes a few seconds. Every start begins with the same data.

## Run

Requirements: Java 21 or newer, Maven 3.9.

```bash
mvn spring-boot:run                       # http://localhost:8080 (PORT=8093 mvn ... for another port)
```

The AI features need an OpenAI API key in the `OPENAI_API_KEY` environment variable. Without a key, the application
still starts, and each AI request ends with an error message.

To present the demo, run `SPRING_PROFILES_ACTIVE=demo mvn spring-boot:run`. This profile keeps development mode but
disables the development tools and Copilot, so that they do not appear over the application or intercept a click.

### With Docker

With Docker, you can run the demo without Java or Maven. The image build compiles the application from the checkout
in production mode. This takes a few minutes.

```bash
docker build -t ai-integrations-demo .
docker run --rm -p 8080:8080 -e OPENAI_API_KEY ai-integrations-demo    # http://localhost:8080
```

`-e OPENAI_API_KEY` passes the key from your shell to the container, so set the variable in your shell first. The key
does not become part of the image. Without a key, the application still starts, and each AI request ends with an error
message.

Charts and Dashboard are commercial Vaadin components. The image is built without a Vaadin license, so the application
shows Vaadin's commercial banner at the bottom of the page.

## Tests

```bash
mvn verify                                # unit tests plus the Spotless format check
```

The Java code is formatted with Spotless and Palantir Java Format. Run `mvn spotless:apply` to format the code before a
commit. The `build` workflow runs `mvn verify` on every pull request and on every push to `v25`.
