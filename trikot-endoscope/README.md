# Trikot Endoscope adapters

Add the adapter to a debug-only source set, not to the release dependency graph. Use the same Trikot version as the rest of the application. These adapters use Endoscope 0.1.0, Kotlin 2.4 and Android compile SDK 36. Android host tests require JDK 21; keep JDK 17 available for the Trikot toolchain.

| Artifact in com.mirego.trikot | Installation on Endoscope   | Targets                 |
| ----------------------------- | --------------------------- | ----------------------- |
| `endoscope-vmd-flow`          | `installTrikotVmdFlow()`    | Android, JVM, iOS       |
| `endoscope-vmd-streams`       | `installTrikotVmdStreams()` | Android, JVM, iOS       |
| `endoscope-viewmodels`        | `installTrikotViewModels()` | Android, JVM, iOS, tvOS |

Use **only one** VMD variant, including transitive dependencies. The two underlying Trikot libraries define the same classes. The Streams installer checks the loaded interface on JVM and Android. Do not rely on Gradle to reject mixed variants. Legacy can coexist with either. The two VMD builds compile the same internal sources and test contract against their respective implementations.

Install on the application's main dispatcher before the first snapshot. Installation is idempotent. These extensions register encoders in `Endoscope.encoders`, not screen nodes. Register screen nodes separately. A custom encoder with priority above 100 takes precedence. See [platform focus](../trikot-viewmodels-declarative-flow/README.md) for Android and Swift hooks.

## Migrating from the integration preview

- Legacy `items` and `elements` are arrays in presentation order. Replace dictionary lookups with a search by `identifier`. A picker index is zero-based in that order. Business objects are not stringified; use the picker item's display name and identifier.
- Lists longer than the requested limit use `{"$list":[...],"total":123,"truncated":true}`. Hidden lists expose no rows or descendant actions. Only visible, encoded rows register actions. Use stable, nonempty, unique identifiers; override the legacy hash-based default. Blank IDs and duplicates within a projection yield `invalidIdentifier` markers. Paths use `elements[id].tap`; literal percent, brackets and period in the ID become `%25`, `%5B`, `%5D` and `%2E`. Prefer the exact action name returned by the runtime.
- `endoscopeCurrentValue()` never subscribes. It reads ReadablePublisher values (including StateFlow and the latest SharedFlow replay through Trikot coroutines-interop), BehaviorSubject values, list-backed JustPublisher values (last item), and these publishers inside ConcretePublisher. An absent subject value, an arbitrary iterable or a derived publisher such as `map` returns `PublisherSnapshot.Stream`. A nullable `just(null)` is a value. If a derived stream is essential, expose the application's existing cached state through a custom encoder rather than starting work during inspection.
- Unknown state is represented by `{"$c":"stream"}`. An unbound legacy `never()` for hidden or enabled defaults to visible or enabled. An unknown bound gate or unknown toggle state prevents mutation. Legacy actions receive a null view context.
- Inputs: `setText {text}`, `setOn {on}`, `select {index}` and legacy `setValue {value}`. Buttons use `tap` and text fields use `submit`. Invalid indices and values return ignored outcomes without changing the model.

## Confidentiality

Password and VMD one-time-code fields return `<redacted>` but still accept input. Use synthetic data: hiding the snapshot does not hide input in CLI arguments, logs or recordings. Remote image URLs omit queries and fragments. Do not put secrets in labels, paths or identifiers.

The VMD fallback `vmdPropertySnapshot()` returns a shallow map of all mapped properties, not an atomic or deep copy. Read it on the application's dispatcher. It cannot infer which arbitrary properties contain private data. Supply a restricted custom encoder or configure runtime path redaction for sensitive screens, including any other property that mirrors a text field.
