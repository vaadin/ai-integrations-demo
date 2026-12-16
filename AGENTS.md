# Instructions for AI agents

## Writing style

This applies to every piece of prose in the repository: code comments, Javadoc, test names, comments in CSS, SQL and
property files, and the README.

This is a demo. Developers read the source to learn how the Vaadin AI components are wired to Spring AI. Many of them
skim, and many are not native English speakers. They must understand a comment on the first read.

### What to avoid

AI agents tend to write comments that sound clever instead of being clear. Do not write like this:

| Problem | Example | Write instead |
| --- | --- | --- |
| A vague everyday verb replaces the technical term | `A provider for a chat that goes on` | `Creates a provider that keeps the conversation history.` |
| A riddle that the reader must decode | `A provider whose every turn stands alone` | `Creates a provider without conversation history. The model sees each message on its own.` |
| A metaphor or a personified object | `A word under a page's heading while the AI answers nobody` | `A badge below the page heading. It is visible while AI requests are disabled or the daily token budget is used up.` |
| A paraphrase of a term that developers know | `what the browser tells of a file it does not send` | `The browser rejects a file that is too large or has an unsupported type.` |
| A noun phrase with a relative clause instead of a sentence | `A budget on the given clock, whose zone decides when the day turns` | `Creates a budget that uses the given clock. The daily limits reset at midnight in the clock's time zone.` |
| Several facts chained with semicolons and colons | `Admitted, the turn starts; refused, the view is told why.` | `Runs {@code start} when the request is allowed. Otherwise passes the reason to {@code refused}.` |
| A denial that only sets up the next sentence ("not X, but Y") | `They are not the security control. The grants of the database account are.` | `Access control is the job of the database account's grants.` |
| Literary or old-fashioned grammar | `so that its view need not`, `whatever became of the view`, `if so`, `as the budget's refusals do` | Say it directly, or leave it out. |

### Rules

1. **Write full, plain sentences.** Start with the subject and use a concrete verb. A sentence has one idea and
   normally fewer than 25 words. Split a long sentence instead of joining its parts with a semicolon, a dash or a
   colon. Use a colon only before a list or an example.
2. **Use the standard technical term.** Write "session", "request", "response", "conversation history", "callback",
   "thread", "time zone", "rate limit", "file metadata". Do not describe a known concept in other words.
3. **Use one word for one thing.** When the code has its own term, such as `Turn` or `Visit`, explain it once in the
   Javadoc of that class with standard terms. Then use the same word everywhere. Do not invent other terms.
4. **Use literal words.** No metaphors, no personification ("the budget sees", "the form takes"), no aphorisms, no
   wordplay.
5. **Follow the Javadoc conventions.** A method comment starts with a verb in the third person: "Returns", "Creates",
   "Rejects". A class comment says what the class does and what its role in the demo is. Add `@param` and `@return`
   only when they say more than the name and the type.
6. **Explain what the code cannot show.** Good subjects are the reason for a decision, a constraint, a threading
   rule, and behaviour of Vaadin or Spring AI that is not obvious. Do not restate what the code says. Do not describe
   how the code changed ("now", "no longer", "previously").
7. **Comment only what needs it.** The default is no comment. See "What gets a comment" below.
8. **Keep it true.** Every statement must match the code. Check the code before you describe its behaviour. When you
   shorten a comment, keep the facts that a reader cannot get from the code.

### What gets a comment

Most code in this repository needs no comment, because the code already says what it does. Before you write or keep a
comment, ask: would a competent Java and Vaadin developer be misled or stuck without it? If not, delete it. Deleting
a comment that is true but not needed is correct.

The code has two kinds of parts:

- **The AI integration.** This is what the demo teaches: how an `AiOrchestrator`, its controllers, the `LlmProvider`,
  the tools and the prompts are wired, and how the model's SQL is restricted. Here a class comment explains the
  wiring in a few short paragraphs, and comments mark each point where the Vaadin or Spring AI API is used in a way
  that is not obvious.
- **Everything else.** This is what the demo needs to run: the token budget, the logs, the Slack feedback, the
  dataset, the entities and repositories, the session beans, the example documents, the layout and the styles. Only
  maintainers read it. A class gets one or two sentences that say what it is for. A method, field or constant gets no
  comment.

In both kinds of parts, keep a comment for these things, in one to three sentences:

- a workaround or a quirk of a library, with the condition under which it can be removed
- a reason that the code cannot show, when the code would otherwise look wrong or unnecessary
- a security or privacy rule, for example which data must not be logged
- a threading or ordering rule

Do not explain a decision that nobody would question. Do not describe what the caller does, how the UI looks, or
what a test for the code checks.

### Tests

A test method name says the behaviour in plain words, for example `rejectsFileOverSizeLimit`. Do not write a sentence
with articles such as `aFileOverTheCapIsRefused`. A test has no comment. The exception is a setup or an expected value that
a reader cannot understand from the name and the body, and then one sentence is enough. A test class has no class
comment.

### Out of scope

Text that the application shows to users and prompts that it sends to the model are behaviour, and tests check them.
Do not change them as part of a comment clean-up.
