# Replacing `org.omg.sysml.logic` in SysON

SysON will implement its own SysML logic on top of `org.omg.sysml.model`, maintained in `SysML-v2-Pilot-Implementation`.
The primary goal is functional equivalence with the Pilot. Tests will compare both implementations and check their behavior against KerML 1.1 Beta 2 and SysML 2.1 Beta 2.
The project is complete when SysON uses the OMG metamodel, SysON logic and the new EMF Edit providers throughout the application and both legacy modules have been deleted.

When the metamodel namespace URI (`nsURI`) and standard libraries change, users must still be able to open existing projects with their data, references and diagrams intact, without manual conversion.

The [TDD roadmap by functional dependency](sysml_logic_tdd_roadmap.md) tracks 23 work packages, their prerequisites, the tests to write first and their acceptance criteria.
Use the [progress table](sysml_logic_tdd_roadmap.md#progress) to check dependencies and status.

## Scope

- Replace all of `org.omg.sysml.logic` in the SysON repository, including services that callers use outside the EMF delegates.
- Keep `org.omg.sysml.model` in the Pilot repository and consume it as a Maven dependency in SysON.
- Use the standard library sources in `SysML-v2-Pilot-Implementation/sysml.library`. A dedicated module must make them available to language services and unit tests without starting SysON.
- Migrate existing projects automatically when users open them with the updated libraries. Agree on and test an individual migration rule for every removed or substantially changed element that has no direct equivalent.
- Preserve every parser, linker and serializer case, its inputs, assertions and coverage. Adapt only the setup and helpers tied to the Pilot when switching engines. Investigate discrepancies and agree on a resolution before changing behavior, resources or assertions.
- Migrate all affected SysON modules to `syson-sysml-logic` and the types provided by `org.omg.sysml.model`. Replace `backend/metamodel/syson-sysml-metamodel-edit` with `backend/metamodel/syson-sysml-logic-edit`. Delete both the old Edit module and `backend/metamodel/syson-sysml-metamodel` before the production switch.

### Development principles

- Use the two Beta 2 specifications to determine expected results. Use the Pilot as the reference for comparison.
- Write tests before implementing each behavior. Follow functional dependencies, implementing the rules needed for the current scenario even if other rules on the same metaclass remain open.
- Group each metaclass's derived properties and operations in one Java class with a matching test class. Give every delegate method dedicated unit tests.
- Read stored model data directly wherever this avoids cascading delegate calls and unnecessary intermediate collections.
- Use a common mechanism to detect specialization cycles in every traversal that needs it. Test both termination and correctness.
- Keep a dedicated comparison module in SysON. After the switch, only this module will need `org.omg.sysml.logic`.
- Keep the current production release in use while validating the candidate build. Switch production over once, after functional validation.
- Recompute results on demand from the current model. The first release has no result cache.
- Monitor large models and interactive editing equally. Report slowdowns that could hinder interactive use. Performance thresholds do not block release.

## Repositories and modules

| Repository                      | Module or consumer                                                                       | Responsibility                                                        |
| ------------------------------- | ---------------------------------------------------------------------------------------- | --------------------------------------------------------------------- |
| `SysML-v2-Pilot-Implementation` | `org.omg.sysml.model`                                                                    | Supply the metamodel's EMF interfaces and classes.                    |
| `syson`                         | `syson-sysml-libraries` (proposed name)                                                  | Package the standard libraries and load them outside the application. |
| `syson`                         | `backend/metamodel/syson-sysml-logic`                                                    | Implement delegates and language services on the OMG model.           |
| `syson`                         | `backend/metamodel/syson-sysml-logic-edit`                                               | Provide EMF Edit item providers and icons for the OMG types.          |
| `syson`                         | `backend/tests/syson-sysml-logic-tests`                                                  | Run the same scenarios against both implementations in isolation.     |
| `syson`                         | Textual toolchain, application services, EMF editing, views, APIs, persistence and tests | Use the OMG model and SysON logic by the end of this project.         |

### Required dependency graph at release

| Dependency              | Allowed consumers                                                                                                             |
| ----------------------- | ----------------------------------------------------------------------------------------------------------------------------- |
| `syson-sysml-metamodel` | None, including the comparison module. Remove the module, its test JAR and all Maven declarations.                            |
| `syson-sysml-metamodel-edit` | None. Remove the old Edit module and its Maven declarations. |
| `syson-sysml-logic-edit` | Consumers of SysML item providers, labels and icons. Keep the logic and library modules independent of EMF Edit. |
| `org.omg.sysml.logic`   | Only `syson-sysml-logic-tests`, for the isolated Pilot comparison.                                                            |
| `syson-sysml-libraries` (proposed name) | The logic module and other language or application consumers that need the standard library catalog. |
| `syson-sysml-logic`     | All former consumers of either implementation use this module for SysML behavior, including the SysON side of the comparison. |
| `org.omg.sysml.model`   | The shared source of SysML types for the new logic, its consumers and both comparison runs.                                   |

Check **direct and transitive dependencies in every Maven scope**, including test fixtures, build profiles and coverage aggregation.
The Pilot logic dependency must never reach another module through the comparison module.

**Proposed dependencies.** The library module depends on EMF and `org.omg.sysml.model`. The logic module uses the library catalog, the model and EMF.
Keep dependencies on the logic module, parser and linker out of the library module. Each consumer installs the delegates before loading resources into its own `ResourceSet`.
Never share mutable model objects across contexts.

**Architecture tests.** Place `ArchitectureConstants.java` and `CodingRulesTests.java` in
`backend/metamodel/syson-sysml-logic/src/test/java/org/eclipse/syson/sysml/logic/`.
Follow the examples in [syson-sysml-export](../../../backend/application/syson-sysml-export/src/test/java/org/eclipse/syson/sysml/export/).
ArchUnit must check production classes in `org.eclipse.syson.sysml.logic` and its subpackages. Keep the comparison module dedicated to exercising both engines.

**On-demand computation.** Do not retain derived property values, operation results or implicit specializations across calls.
The delegate references held by generated EMF classes identify the objects that perform computations. They do not store the results.

## Organizing the logic by metaclass

Under the proposed naming convention, metaclass `X` has an `XOperations` class in `src/main/java` and an `XOperationsTests` class in `src/test/java` of the logic module.
The comparison module reuses scenarios across both implementations.

| Metaclass                  | Logic                                | Tests                                     | Example                                                 |
| -------------------------- | ------------------------------------ | ----------------------------------------- | ------------------------------------------------------- |
| `Element`                  | `ElementOperations`                  | `ElementOperationsTests`                  | Default name of a `Package` instance                    |
| `Feature`                  | `FeatureOperations`                  | `FeatureOperationsTests`                  | Effective name of a redefining feature                  |
| `ConjugatedPortDefinition` | `ConjugatedPortDefinitionOperations` | `ConjugatedPortDefinitionOperationsTests` | Conjugated port name after the original port is renamed |

**EMF integration.** Register properties and operations explicitly using `SysMLPackage.Literals`.
Provide an EMF setting delegate factory and an invocation delegate factory. Their delegates translate calls into typed Java method calls.
The Pilot looks up classes by reflection. Explicit registration allows an inventory test to identify missing rules.

**Inheritance.** Place each rule with the metaclass that defines it and each specialization with the metaclass that redefines it.
Exercise the public model API to verify that the runtime type selects the correct implementation.
For an abstract metaclass, use a concrete instance that inherits the behavior under test.

**Shared calculations.** `Element::name` and `effectiveName()` must return the same result.
Both entry points can share a Java method that selects the name calculation by runtime type without re-entering EMF.
Testing only that method would miss a delegate selection error.

### Reading stored relationships

The Pilot derives `ownedRedefinition` through `ownedSubsetting` and `ownedSpecialization`.
A derived list may evaluate its contents lazily. Iterate over the result in tests to expose all the work that the call triggers.

For the stored part of `getOwnedRedefinition()`, inspect `getOwnedRelationship()` directly.
Keep only `Redefinition` instances whose specific end is the current `Feature`.
In model version `0.64.0`, `Redefinition.getRedefiningFeature()` holds this reference.
Exclude an owned relationship if its source differs or is missing.
Test separately whether the public getter must also expose inferred links. Use the [package 10 comparison](sysml_logic_tdd_roadmap.md#10-semantic-libraries-and-implicit-specializations) to distinguish the contracts of individual getters.
Check EMF behavior for reads, modifications, uniqueness and proxy resolution against KerML 1.1 Beta 2 §8.3.3.1.10 and §8.3.3.3.4.

### Shared traversal and cycle detection

The proposed traversal context tracks EMF objects by identity for the duration of a single calculation.
For a closure, track visited states. For a path-dependent traversal, track states active on the current path and remove them when leaving it.
Include parameters that affect the result in the state. Prefer an explicit stack for deep chains. Release the context even if the operation fails.

Each rule determines how to handle a repeated state.
For example, `allSupertypes()` includes the starting type and every reachable type exactly once.
A reachability query must explore remaining branches before concluding that a target is absent.
Cover cycles, diamonds and branches leading out of cycles in specialization, inheritance, typing, redefinition and import traversal.

### Implicit specialization and inheritance

**Shared service and metaclass rules.** [Package 10](sysml_logic_tdd_roadmap.md#10-semantic-libraries-and-implicit-specializations) implements the common algorithms inside `syson-sysml-logic`. Each affected package owns the rules and tests for its metaclasses and consumers. Packages 05–09 use controlled inputs where necessary. Package 10 reruns those cases with the shared service.

Separate the relationships stored in EMF, the direct specializations inferred by rules, and the members inherited through those specializations. A stored relationship may itself carry `isImplied=true`. Each operation defines which relationships it can see. Distinguish two independent choices in tests. A user model can contain materialized implied links regardless of how the standard libraries are packaged. Decide the library representation in package 20 after checking historical references.

For example, given `part def Vehicle;` and `part def Car :> Vehicle;`, the Pilot infers `Parts::Part` for both. In its reduced view, `Car` already reaches that type through `Vehicle`. Removing the redundant direct candidate must preserve reachability. Verify inherited members and name resolution separately.

| Responsibility | Behavior |
| --- | --- |
| Read stored relationships | Scan `ownedRelationship` directly. Check source, kind and implied status. Keep the stored selection independent of the inference rules. |
| Infer direct candidates | Apply rules for the metaclass, owner, role and semantic metadata. Resolve library targets in the current model. Record the relationship kind, target and originating rule for diagnosis. |
| Select the view | Distinguish candidates from the reduced set of direct links. Apply redundancy rules by relationship kind. Preserve distinct redefinitions and handle materialized equivalents. Never insert links during a read. |
| Traverse and inherit | Use the shared traversal context. Apply the operation's exclusions, visibility and redefinition rules. Keep a pending computation distinct from a completed empty result. Retry after linking or editing with a fresh context. |

Keep all working state local to one query. A repeated state on the active path must leave other branches available. Do not start a second reduction while computing candidates. Measure repeated evaluations on deep diamonds and during linking before considering any cache.

### Editing incomplete models

**Keep editing possible while references are unresolved.** Continue traversing valid branches and return the results that each operation can determine under its contract. Preserve resolution diagnostics. Never invent a missing target or suppress an implementation error to return a partial result.

For example, if `Car` specializes `Vehicle` and an unresolved second parent, keep `Vehicle::engine` accessible. When the second parent resolves, recompute on the next read. Check whether a redefinition changes the visible target or a second member makes the name ambiguous.

Compare both model states with the Pilot, including any exceptions. Analyze every difference and decide together which behavior to adopt before accepting the case or changing the test. Keep a regression test for the agreed behavior.

## Conformance and comparison

The [2026-10 distribution](https://github.com/Systems-Modeling/SysML-v2-Release/releases/tag/2026-10) contains the provisional KerML 1.1 Beta 2 and SysML 2.1 Beta 2 documents.
Some assertions in `FeatureChainRedefinitionMetaclassTest` already rely on them.

**Structural conformance** covers model members and signatures, multiplicities, redefinitions, subsetting and delegate registration.
The structural inventory alone cannot establish equivalence.

**Behavioral conformance** covers the results of each property and operation in equivalent model states.
Check values, target identity, collections, absent values, prescribed order, side effects, errors, cycles and reads after changes.
Compare observations with the Pilot and independently check the applicable Beta 2 clauses.

### Consulting OMG issues when a difficulty arises

Consult OMG issues only when the Beta 2 text and the observed Pilot behavior leave an ambiguity, an unexpected result or a discrepancy unresolved. Skip routine issue reviews at baseline and at the start of each package.

When needed, search the [KerML 1.1 task force](https://issues.omg.org/issues/task-force/KERML11), the [SysML 2.1 task force](https://issues.omg.org/issues/task-force/SYSML21) or the [KerML 1.0 history](https://issues.omg.org/issues/task-force/KERML_). These trackers cover the specifications and libraries. Reproduce the behavior on the pinned Pilot revision before attributing a defect to its implementation.

If a relevant issue provides an example, turn it into a minimal test. Check the disposition and the version that incorporates the resolution. A closed issue may have been deferred. An open proposal or a later correction cannot change the Beta 2 expectation on its own. If the text remains ambiguous or results differ, record the alternatives and decide together before changing the assertion. An open OMG issue alone does not block a package.

For example, [KERML11-72](https://issues.omg.org/issues/KERML11-72) describes how a redundant implied specialization can change which redefinitions a type inherits. [SYSML21-311](https://issues.omg.org/issues/SYSML21-311) applies that problem to a substate inheriting two features named `this`. Compare the identities of the inherited features and name resolution with and without the redundant link. Checking reachable supertypes alone would miss this difference.

### Comparison module

Keep the comparison module after migration. Run each engine in its own JVM using the same version of `org.omg.sysml.model`.
Initialize the factories before creating the first element. Isolation prevents a run from reusing the static invocation delegate for `ElementImpl.effectiveName()` from another run.

At startup, verify factory identity and check that the competing implementation is absent from the classpath.
Initialize equivalent models for the two runs. A missing scenario or a startup error must fail the comparison.
Before the switch, verify the [required dependency graph](#required-dependency-graph-at-release) across the entire reactor and inspect the packaged application.

### Test-driven development

1. Identify the Beta 2 clause and write a test through the OMG model API.
2. Observe the expected failure with the new logic, implement the minimum to pass, then refactor while keeping the tests green.
3. Run the same scenario against the Pilot in a separate JVM. Conformance tests must also run independently of the Pilot.
4. Record the runtime type, property or operation, clause, dependencies, test and comparison result. Identify inherited and generic behavior explicitly so omissions are visible.

**Discrepancies.** Pause acceptance of the affected case. Present the smallest reproducer, versions, observations from both implementations, normative rule, impact on SysON and possible remedies.
Agree on the resolution together and retain a regression test. Never change expectations just to turn a failure green.

**First proposed scenario.** In `ElementOperationsTests`, name a `Package`, rename it and clear its name.
Then exercise `ConjugatedPortDefinitionOperationsTests`. Navigate from the conjugated definition through its stored relationships to the `PortConjugation` referencing the original port.
These are semantic dependencies between rules. Share direct calculations to avoid cascading delegate calls.

On the same conjugated port, check that `getName()` and `effectiveName()` both return `~fuelPort`, then `~airPort`, then `null` as the original name changes.
Compare with the Pilot. The existing `MemberNameProviderTests` cover only the linker service.

**Integration evidence.** Reuse the model shared by `ImportSysMLModelTest.checkConjugatedPortCreation` and `ImportExportTests.checkConjugatedPortUse`.
Import must resolve `~TempPort` to the expected single conjugated definition. Export must reproduce the input text.
Check the model in package 12 and the textual round trip in package 17. Run both application tests in package 19 once their helpers and consumers use the OMG model.

## One production switch after functional validation

The current application uses the SysON metamodel and the textual toolchain uses Pilot logic. Change these consumers in the candidate build only. Tests of the new logic must never fall back to the Pilot.
Generated classes may initialize delegates they never invoke. Report an unimplemented rule when called, with the runtime type and requested member.

### Proposed acceptance criteria

- `CodingRulesTests` runs SysON's shared rules against the logic module's production classes.
- Dedicated tests cover every delegate method and specialization. Scenarios verify selection and behavior for inherited and generic rules.
- All existing parser, linker and serializer tests pass. Compare case lists and outcomes with package 01. Maintain at least the baseline JaCoCo coverage in each module under equivalent settings and scope. Review any change in scope together before comparing rates.
- The compact application suite and its supporting tests pass with the OMG model and SysON logic. Every behavior in the package 01 inventory has a passing retained test or a verified replacement. Unexplained gaps, skipped cases and unresolved discrepancies block release. Rerun the accepted suite after removing both legacy modules.
- Conformance tests pass. The team has reviewed and agreed on every discrepancy with the Pilot or the historical results. An unresolved discrepancy blocks the switch.
- Parsing, resolution, import and export pass with SysON logic alone, including libraries, unresolved references, edits and serialization without side effects.
- Existing projects retain their access rights. The system commits the migration before opening succeeds, even when the first user has read-only access. Reopening preserves targets without repeating the migration. Protected documents and referenced publications remain unchanged.
- A [migration failure](#failure-and-recovery) prevents the entire project from opening, including in read-only mode. The original data remains intact and the user receives a diagnostic.
- Every previously referenceable target without a direct replacement has a documented migration rule validated on a representative project. An unhandled removal blocks the switch.
- The packaged `syson-sysml-logic-edit` JAR supplies the expected providers, labels and icons for OMG objects. Editing an element refreshes its presentation in the application.
- Both legacy module directories are gone. A clean reactor build resolves neither `syson-sysml-metamodel` (including its test JAR) nor `syson-sysml-metamodel-edit`, even for migration tests.
- Only `syson-sysml-logic-tests` resolves `org.omg.sysml.logic`. The shipped application includes `org.omg.sysml.model`, `syson-sysml-logic`, `syson-sysml-logic-edit` and the selected standard library catalog. It excludes all three retired dependencies.

### Application integration tests and project migration

[Package 19](sysml_logic_tdd_roadmap.md#19-migrate-application-consumers) ports application consumers and their test infrastructure. At SysON revision `b8c3607b7`, 102 test files directly import classes from the old metamodel. The application also uses its test JAR. Port shared helpers, factories, assertions and registrations while preserving the behaviors under test.

The source contains 713 `@Test` and 136 `@ParameterizedTest` declarations. The latter can produce multiple cases. Use a clean package 01 run to determine the actual number of invocations and distinguish integration tests from other tests in the module.

**Why package 20 matters.** Of the 56 SQL files in `backend/application/syson-application/src/test/resources/scripts/database-content/`, 55 store the old SysON namespace in both document JSON and `semantic_data_domain`. Of 517 uses of `@GivenSysONServer`, 516 reference 47 of these files across 110 Java files. These counts describe the inputs. A test exercises migration only if it loads the affected data.

Run `ImportSysMLModelTest` on a blank project in package 19. Run `SysONExplorerTests` with its original `GeneralView-Empty.sql` in package 20. A failure to load that project can prevent the explorer assertions from running. Keep the historical inputs intact and exercise the same migration path as production.

Package 19 ends when the migrated application can create, edit, save and reopen a new project and the targeted consumer tests pass. [Package 20](sysml_logic_tdd_roadmap.md#20-migrate-existing-projects-automatically-on-open) then verifies migration with the original historical fixtures.

### Rebuilding the application integration suite

[Package 21](sysml_logic_tdd_roadmap.md#21-rebuild-and-validate-the-application-integration-suite) keeps the historical application suite runnable as a temporary reference. Replace one group at a time. Map each original case, including parameter combinations, to the behaviors it protects and the tests that will keep protecting them. Several cases may share a replacement.

Keep the package 01 baseline for comparison with the original release. On the migrated application, run the ported reference tests and their replacements on equivalent inputs. Check that they detect the same relevant regressions. Retire a case only after recording this evidence and jointly resolving any discrepancy. Keep the original test when the evidence is incomplete. This decision applies to application integration tests only. The parser, linker and serializer suites keep their existing requirements.

The [backend CI step](../../../.github/workflows/build.yml#L106) runs Maven `clean verify` for the whole reactor. At revision `74e0f116f`, [run 9275](https://github.com/eclipse-syson/syson/actions/runs/50116826666/job/154528169155) and [run 9276](https://github.com/eclipse-syson/syson/actions/runs/50117358993/job/154530039046) each passed 1,282 cases in `syson-application`. Maven reported 53 min 23 s and 41 min 28 s for that module, respectively. Five classes accounted for about 42% of the summed Surefire class times in both runs. These figures do not establish which cases are redundant.

**CI duration.** Track changes in the duration of `Build the backend` across comparable runs. Report timings for `syson-application` and individual test groups separately. No numerical target applies for now. Build duration does not determine release readiness.

### Automatic migration on opening a project

**Commit the migration before reporting a successful open.** Convert legacy data in memory, validate the entire project and persist the changes atomically. Users need no manual conversion, edit or save. Closing immediately leaves the migration in place.

The legacy `nsURI` is `http://www.eclipse.org/syson/sysml`. The current OMG value is `https://www.omg.org/spec/SysML/20250201`. Confirm the latter against `SysMLPackage.eNS_URI` in package 01. The namespace identifies the metamodel. A document's migration version and its library references provide separate evidence about what still needs conversion.

#### Opening a project

1. **Check access and identify the inputs.** Verify that the user can open the project before starting any migration. Record the expected documents, dependencies, representations and their migration versions. Check each namespace binding in the JSON `ns` map. Interpret qualified types through their bound prefix. Preserve other namespaces, user text and resources that already use the target format.
2. **Load in dependency order.** Install SysON delegates, load the selected standard catalog, then load referenced user libraries and project documents. Preserve the order of earlier migrations. Resolve legacy types and features before EMF needs them, without the legacy classes. Check cross-document links after all resources are available.
3. **Resolve references.** Apply the same approved mapping to semantic references and diagram targets. Check the target type and owning document or library against the mapping. Preserve existing unresolved references and diagnostics in incomplete models. A previously valid reference that becomes unresolved is a migration failure.
4. **Validate the whole project.** Check all expected documents and representations, including diagrams the user has not opened. Validate both `representation_metadata.target_object_id` and the relevant `targetObjectId` fields in representation content. A nested diagram element may target a different object from the diagram itself.
5. **Commit the migration.** The system persists the converted project documents eligible for migration, domain URIs, affected diagram metadata and content, and migration versions in one transaction. Preserve unrelated domains. Recheck the project version before writing so concurrent opens cannot apply the same conversion twice.
6. **Expose the project.** Return the editing context to the UI or API only after the commit succeeds. Already migrated and native projects require no migration write.

In tests, verify the committed data from a separate transaction immediately after opening. Close without editing and reopen twice in fresh contexts. Compare stable IDs and semantic targets with the package 01 baseline. Measure first-open migration separately from later opens, especially for projects with many diagrams.

The current [namespace check](../../../backend/application/syson-application-configuration/src/main/java/org/eclipse/syson/application/migration/MigrationParticipantService.java) returns after the first binding and its type lookup assumes the literal prefix `sysml:`. Cover alternate prefixes and namespace order before reusing this code. Check project discovery and verify publishing eligibility through `PredicateCanEditingContextPublishSysMLProject` before and after the domain changes.

#### Mapping standard library references

Keep versioned compatibility data in the application migration layer. The dedicated library module supplies the target catalog and its identifiers. It must load without project persistence, legacy Java classes or the historical SQL fixtures.

For each historical catalog, record the source resource URI, fragment, identifier kind, metaclass and qualified name or owning path. Record the corresponding target URI, fragment, metaclass, evidence and regression test. A name match alone cannot establish identity. Check the expected reference type even when the identifier survives.

| Historical input | Required handling |
| --- | --- |
| A resource-local ID from before the 2025 migration | Use the existing [ID mapping](../../../backend/application/syson-application-configuration/src/main/resources/migration/stdlib_oldId_to_elementId.txt) where applicable, then verify the resulting `elementId` against the target catalog. |
| A reference already using `elementId` | Skip the old ID conversion. Check for a resource move or type change and preserve a compatible target. |
| A typed URI or diagram target | Update the type, resource URI and fragment as needed. For a bare diagram ID, establish a unique target in context before replacing it. |
| A reference to a stored implied link | Verify that its identity and meaning survive save and reload with each library variant. Record a specific migration if the computed variant cannot resolve that identity. |
| A missing, ambiguous or incompatible target | Review it individually with the team. Record the agreed transformation and a test protecting a neighboring reference. Never pick the first candidate or silently drop a reference. |

The [2025 model participant](../../../backend/application/syson-application-configuration/src/main/java/org/eclipse/syson/application/migration/StandardLibrariesElementsReferencesMigrationParticipant.java) can replace a fragment while retaining the URI prefix. The [diagram participant](../../../backend/application/syson-application-configuration/src/main/java/org/eclipse/syson/application/migration/StandardLibrariesElementsDiagramMigrationParticipant.java) handles bare IDs. Use one mapping decision for both paths. For example, a move to a new library resource can leave the old URI pointing at the wrong resource even if its fragment is correct.

Pilot commit `127fe0b2d` removed the binding `accept.receiver = triggerTarget` from `TransitionPerformances`. The old connector exists in SysON's libraries. No affected sample project has been identified. Build a fixture and agree on its treatment before implementing the rule.

#### User libraries and read-only resources

- **Imported by copy.** Migrate the project's independent copy. Preserve local changes without adding a dependency on the published library.
- **Imported by reference.** Resolve the published version in memory. Preserve its namespace, name, version and dependency. Do not edit the publication, create an independent copy or upgrade it implicitly. Load a shared transitive dependency once per context.
- **Protected documents.** In a mixed project, migrate writable documents while leaving protected content intact. Preserve the domains needed for discovery. A later load may still need to interpret protected legacy content.
- **Read-only users.** An authorized reader can be the first person to open a legacy project. The system performs only the writes required for migration. The reader retains the same permissions throughout and receives a read-only context after the commit. Protected documents and referenced publications remain unchanged regardless of who opens the project.

#### Failure and recovery

**If migration fails, refuse to open the entire project.** Treat serialization and commit failures as migration failures. Discard the failed context, roll back all migration and initialization writes and leave the original project unchanged. Do not offer read-only access or a partially recovered copy.

Tell the user which project failed to open and why. Include the failing step and the affected document, reference or diagram when known. After the cause is corrected, retry from the unchanged source in a fresh context.

An unresolved reference already present in an incomplete model does not by itself constitute a migration failure. Preserve its diagnostic and allow the project to open if migration succeeds.

In Sirius Web `v2026.12.0`, `EditingContextSearchService.findById` declares a read-only transaction. Trace the actual project opening path and locate the writable transaction that can complete before the context is exposed. Keep ordinary lookups free of migration writes.

- `ResourceLoader` and `ResourceToDocumentService` can return an empty result after an error. `EditingContextPersistenceService` collects the documents it receives, and `SemanticData.updateDocuments` treats missing document IDs as removals. Check for unexpected omissions before saving. Distinguish failed loads from deliberate deletions.
- Domain URIs are collected across documents. An existing read-only document can keep its original bytes, and a domain-only change may leave the document set unchanged. Verify the persisted domain set explicitly.
- The [diagram initialization hook](../../../backend/application/syson-application-configuration/src/main/java/org/eclipse/syson/application/migration/DiagramOnViewUsageMigrationHook.java) can also write metadata and content before a normal save. Trace these writes before choosing the transaction boundary.

An editing snapshot omits standard libraries and restores documents with migration participants disabled. Use snapshots to test undo and redo. Rehearse release rollback separately with the original application, catalog and data.

## Dependencies and transition

In `org.omg.sysml.model` version `0.64.0`, delegate annotations cover 328 properties and 70 operations.
One operation can have several implementations depending on the runtime type. Repeat the inventory for the target versions.
The replacement also covers linker utilities, library access and implicit specializations configured during import.

Import currently converts OMG elements to SysON objects. Export projects those objects back onto the OMG model.
Package 18 creates `backend/metamodel/syson-sysml-logic-edit` in SysON. It supplies the `*ItemProvider` classes, adapter factory, resource locator and `plugin.properties` for the OMG metamodel.
Package the existing SVG icons in `syson-sysml-logic-edit` with their contents and relative paths under `src/main/resources/icons/` intact. Keep the legacy providers working until their consumers migrate. Only the new module supplies the icons at release.
The Edit module uses EMF Edit, `org.omg.sysml.model` and `syson-sysml-logic`. Keep this dependency one-way so the language layer can run without UI resources.
Compare the existing providers and icons with the selected OMG classes. Test provider selection, labels, images, property descriptors and change notifications before porting them.

Package 19 moves application consumers to the OMG model, registers the new adapter factory and replaces legacy test utilities.
Remove the two model-to-model conversions once the consumers use the same types. Preserve migration of stored data across the different namespace URIs.
After package 21 validates the compact suite, package 22 removes both legacy modules and verifies the entire build before the production switch in package 23.

### Qualifying standard libraries

The Pilot checkout `2026-10-obeo.1` contains 36 versioned KerML files and 58 versioned SysML files.
Its local KPAR archives contain textual sources. Prepare the library resources reproducibly from these unmodified texts.
The two XMI variants in the separate release distribution do not define the new module's content.

Pilot commit `364c6970a` changed `Flows::messages` in `Flows.sysml` to an action. Its subject cites [SYSML21-681](https://issues.omg.org/issues/SYSML21-681) and its description refers to [SYSML21-324](https://issues.omg.org/issues/SYSML21-324). Consult these records if the difference remains unexplained after comparison with Beta 2.
Test the Pilot declaration as written, its ends and redefinitions, and traversal termination.
Keep the difference from Beta 2 in the conformance report. Agree on any change in behavior together.

**Proposed experiment.** In package 07, prepare two variants from the same Pilot texts. One leaves implicit relationships for SysON to compute and the other stores them.
In package 10, check resolution, supertypes, identifiers and cyclic traversals for duplicates. Compare linker results in package 17.
In package 20, use the same historical projects with both variants. A variant is eligible only if it preserves agreed behavior and resolves all previously valid targets, including references to implicit elements, after save and reload. Record the decision and any required mappings. Compare load and editing costs separately.

### Serialization

`StoredModel.existingElementId` currently uses reflection to read the private `ElementAdapter.elementId` field.
Export must be able to read an existing identifier without creating one.
Preserve the behavior covered by `HtmlTextOutputTest.reportsOnlyExistingElementIds`.

## Performance monitoring

`SysMLSerializationPerformanceIT` provides a manual baseline without thresholds.
Its fixtures include `generated_10k.sysml` and `C.sysml`. It times parsing and serialization.
Reference resolution and reads after edits still need instrumentation.

| Workload            | Proposed scenarios                                                                                | Measurements                                                                              |
| ------------------- | ------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Large models        | Import and export identical models. Isolate context copying, reference resolution and conversion. | Median duration per stage and end to end, peak memory and allocations                     |
| Interactive editing | Read, rename, move and change inheritance, then reread dependent properties.                      | 95th percentile latency after edits, repeated read cost and memory retained after closing |

Reuse functional scenarios in separate JVMs and verify the results before comparing timings.
Release does not require a minimum speedup or a performance threshold.
While the editor uses the old metamodel, measure interactive operations directly on OMG objects.
When the application migrates, repeat those operations in SysON and compare refresh latency with the current version.

Report any slowdown that could affect interactive use. Include the action, model size, observed latency and expensive work.
Distinguish a suspected issue from a reproducible slowdown.
For example, editing an expression in `SysMLExpressionEditor` passes the project context through the parsing service to `SysMLParsingService.linkAndConvert`, which copies resources before resolution.
Measure the copy separately from the delegates. Its impact has yet to be measured.

Consider caching in a later release only if measurements justify it.
