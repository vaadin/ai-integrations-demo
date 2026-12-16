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
7. **Match the length to the importance.** The AI wiring is the point of the demo, so explain it well: the
   orchestrators, providers, tools, prompts and the budget. Keep other comments to one or two sentences. Plain code
   needs no comment, for example a getter, a simple entity field or a repository method with a clear name.
8. **Keep it true.** Every statement must match the code. Check the code before you describe its behaviour. When you
   shorten a comment, keep the facts that a reader cannot get from the code.

### Tests

A test method name says the behaviour in plain words, for example `rejectsFileOverSizeLimit`. Do not write a sentence
with articles such as `aFileOverTheCapIsRefused`. Add a comment to a test only when the reason for the test or its
setup is not obvious from the name and the body.

### Out of scope

Text that the application shows to users and prompts that it sends to the model are behaviour, and tests check them.
Do not change them as part of a comment clean-up.
