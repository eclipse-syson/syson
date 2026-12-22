# SysML logic TDD roadmap by functional dependency

This is the working record for [replacing `org.omg.sysml.logic` in SysON](replacing_org_omg_sysml_logic.md).
It covers KerML 1.1 Beta 2 and SysML 2.1 Beta 2, the textual toolchain, all application consumers and automatic migration of existing projects when opened.
Release requires deleting `backend/metamodel/syson-sysml-metamodel` and `backend/metamodel/syson-sysml-metamodel-edit` and meeting the [dependency rules](replacing_org_omg_sysml_logic.md#required-dependency-graph-at-release).
Independent work packages can proceed in parallel once their prerequisites are met.

## Resume here

**Current handoff.** The 23 work packages are defined. Implementation has not started.
The preliminary inventory still needs to be reproduced against the chosen artifacts.

**Next action.** Start [01 Establish the functional baseline](#01-establish-the-functional-baseline).
Record the revisions, JDK and Maven profiles, then run the unchanged parser, linker, serializer and full `syson-application` suites before changing dependencies.

**Outstanding decisions.** Compare both library variants in 07, 10 and 17. Decide how to store implicit relationships in 20.
Review each library target without a direct replacement individually. Neither decision prevents starting 01.

**Implicit specializations.** Package 10 implements the [shared service](replacing_org_omg_sysml_logic.md#implicit-specialization-and-inheritance). Each affected package tests its own rules and consumers. The storage decision remains open.

## Progress

Use this table for prerequisites, status and evidence. The checkboxes under each package show what remains. Where work can start early, check the completion prerequisites before marking the package done.
Use `Ready` when work can start, `Pending` for unmet prerequisites, `In progress` for partial work, `Blocked` for a dependency or decision that prevents progress, and `Done` once all checks have supporting evidence.

| Work package | Prerequisites | Status | Evidence or blocker |
| --- | --- | --- | --- |
| [01 Establish the functional baseline](#01-establish-the-functional-baseline) | None | Ready | — |
| [02 Register delegates and isolate the two engines](#02-register-delegates-and-isolate-the-two-engines) | 01 | Pending | — |
| [03 Names and polymorphic dispatch](#03-names-and-polymorphic-dispatch) | 02 | Pending | — |
| [04 Structure, membership and identity](#04-structure-membership-and-identity) | 02, 03 | Pending | — |
| [05 Derived collections and specialization relationships](#05-derived-collections-and-specialization-relationships) | 04 | Pending | — |
| [06 Graph traversal and type cycles](#06-graph-traversal-and-type-cycles) | 05 | Pending | — |
| [07 Catalog and load standard libraries](#07-catalog-and-load-standard-libraries) | 01 to inventory sources, 02 and 04 to load | Pending | — |
| [08 Namespaces and imports](#08-namespaces-and-imports) | 04, 06, 07 | Pending | — |
| [09 Inheritance, typing and redefinition](#09-inheritance-typing-and-redefinition) | 05, 06, 08 | Pending | — |
| [10 Semantic libraries and implicit specializations](#10-semantic-libraries-and-implicit-specializations) | 07–09 | Pending | — |
| [11 KerML behaviors, expressions and multiplicities](#11-kerml-behaviors-expressions-and-multiplicities) | 09, 10 | Pending | — |
| [12 SysML structure, usages and ports](#12-sysml-structure-usages-and-ports) | 03, 09–11 | Pending | — |
| [13 Associations, connections, interfaces and flows](#13-associations-connections-interfaces-and-flows) | 09–12 | Pending | — |
| [14 Actions, calculations, states and transitions](#14-actions-calculations-states-and-transitions) | 11–13 | Pending | — |
| [15 Constraints, requirements, cases, views and SysML metadata](#15-constraints-requirements-cases-views-and-sysml-metadata) | 10–14 | Pending | — |
| [16 Replace direct calls to Pilot services](#16-replace-direct-calls-to-pilot-services) | 02, 04 to start, finish after 15 | Pending | — |
| [17 Verify the textual toolchain and libraries](#17-verify-the-textual-toolchain-and-libraries) | Start as 03–16 become testable, finish after 15 and 16 | Pending | — |
| [18 Build the SysML EMF Edit module](#18-build-the-sysml-emf-edit-module) | 01, 02 to start, finish after 16 | Pending | — |
| [19 Migrate application consumers](#19-migrate-application-consumers) | 01, 17, 18 | Pending | — |
| [20 Migrate existing projects automatically on open](#20-migrate-existing-projects-automatically-on-open) | 01, 07, 19 | Pending | — |
| [21 Rebuild and validate the application integration suite](#21-rebuild-and-validate-the-application-integration-suite) | 01, 19, 20 | Pending | — |
| [22 Remove both legacy modules and verify dependencies](#22-remove-both-legacy-modules-and-verify-dependencies) | 21 | Pending | — |
| [23 Switch production over once](#23-switch-production-over-once) | 01–22 validated | Pending | — |

### How to resume and hand off work

1. Read **Resume here**, the [progress table](#progress), the active package and the latest session entry. Check the referenced revision, working tree, tests and open decisions before picking up an unfinished change.
2. Check off individual tasks as you verify them. Split a task into smaller checkboxes when only part of it is complete. Keep failed or unverified checks open.
3. Before stopping, update the affected rows, link to durable evidence such as a commit, pull request, test class or report, and append a session entry. Record the last failing test and the exact command to rerun it if work stops mid-cycle.
4. Replace **Resume here** with the last verified result, any blocker and the next concrete action. Mark newly available packages ready. Reopen affected checks if later changes invalidate their evidence.

### Session log

Append one entry for each development session. Keep previous entries so someone else can reconstruct the work.
Record uncommitted changes by file path if there is no commit yet.

| Date | Package | Revision or files | Verified change | Test command and result | Blocker or decision | Next action |
| --- | --- | --- | --- | --- | --- | --- |
| — | — | — | No development session recorded yet | — | — | Start 01 |

### Discrepancies and migration decisions

Keep one entry per case and reference it from every affected package. Record both observed results and the applicable clause.
Update the decision and link its regression test when agreed. Keep agreed decisions separate from pending regression evidence.
The links below document the origins of known examples. If you consult an OMG issue to resolve a difficulty, record the link, review date, status, disposition, affected and fixed versions, and whether the change appears in Beta 2. Mark unverified information explicitly. Keep the Pilot revision and observations separate from the issue report.

| Case | Packages | Observation | Decision or follow-up | Regression evidence |
| --- | --- | --- | --- | --- |
| Stored implied parent | 06, 10 | The Pilot's `TypeUtil.getSupertypesOf` reads stored links before checking `excludeImplied`. The Ecore description of `supertypes(true)` excludes stored implied links. | Reproduce on a non-conjugated type with one stored implied parent and check KerML Beta 2. | Pending |
| Inherited redefinitions and substate `this` | 09, 10, 14 | [KERML11-72](https://issues.omg.org/issues/KERML11-72) and [SYSML21-311](https://issues.omg.org/issues/SYSML21-311) describe a possible second inherited feature. | Compare target identities and name resolution before and after reduction. | Pending |
| Named arguments | 11, 17 | [KERML_-58](https://issues.omg.org/issues/KERML_-58) was resolved for KerML 1.0b4. | Verify the rule in 1.1 Beta 2. Compare reversed named arguments with positional arguments. | Pending |
| `Flows::messages` | 07, 10, 13, 20 | The Pilot declares an action. SysML Beta 2 §9.2.9.2.5 describes a `FlowUsage`. Commit `364c6970a` references [SYSML21-681](https://issues.omg.org/issues/SYSML21-681) and [SYSML21-324](https://issues.omg.org/issues/SYSML21-324). | Preserve the Pilot texts. Check both ends, redefinitions and cycles. Review the behavioral difference together. | Pending |
| [Migration commit on open](replacing_org_omg_sysml_logic.md#opening-a-project) | 19–21, 23 | A user may close the project without editing it. | Agreed. Commit the validated migration atomically before reporting success. Reopening needs no migration write. | Pending |
| [First open by a reader](replacing_org_omg_sysml_logic.md#user-libraries-and-read-only-resources) | 19–21, 23 | A reader may open a legacy project before any editor. | Agreed. The system commits the migration without granting the reader write access. | Pending |
| [Migration failure on open](replacing_org_omg_sysml_logic.md#failure-and-recovery) | 20, 21 | A failed load can leave an incomplete editing context. | Agreed. Refuse all access to the project, including read-only access, for the failed attempt. Preserve the original data and report the cause. | Pending |
| Historical library IDs | 01, 07, 20 | The 2025 participants migrate model URI fragments and diagram IDs separately. A surviving ID may point to a moved or incompatible target. | Verify both paths against the same versioned mapping and check the target metaclass. | Pending |
| Removed `TransitionPerformances` binding | 07, 20 | Pilot commit `127fe0b2d` removed a connector still present in the old catalog. | Create a historical fixture and agree on a specific migration before implementing it. | Pending |

## Rules for every work package

- Write the test in the relevant metaclass test class before implementing the behavior. Confirm it fails for the expected reason, implement the minimum to pass, then refactor and rerun the suites.
- For each implicit rule, test its triggering condition, a case where it must not apply and a change to the model. Record the expected links and their effects on the affected operations in the metaclass tests.
- Exercise every delegate method and polymorphic variant through the OMG model. Add direct algorithm tests where they help diagnose failures.
- In the inventory from package 01, link each case to its Beta 2 clause, Ecore member, runtime type, prerequisites, responsible package, test and comparison result. The examples below are starting points. Account for all members and specializations.
- [Consult OMG issues](replacing_org_omg_sysml_logic.md#consulting-omg-issues-when-a-difficulty-arises) only if the Beta 2 text and Pilot behavior leave a question unresolved. Link any issue used in the analysis to the affected test.
- Verify values, target identity within each model, multiplicity, missing values, prescribed order, duplicates, mutations and relevant side effects.
- [Keep incomplete models editable](replacing_org_omg_sysml_logic.md#editing-incomplete-models). Test what each operation can determine before and after resolution. Preserve valid branches and diagnostics. Compare both states with the Pilot, including exceptions, and decide together how to handle each discrepancy.
- Preserve existing test cases and expectations. Only [package 21](#21-rebuild-and-validate-the-application-integration-suite) may retire application integration cases after verifying their replacements. For any discrepancy, keep the minimal reproducer, versions and observations from both engines. Analyze it and agree on a resolution together before changing expectations. Leave affected checks open until resolved.
- Rerun prerequisite tests and available comparison scenarios. Report noticeable slowdowns with enough context to reproduce them. Performance measurements do not block acceptance.

## Foundations and first scenarios

### 01 Establish the functional baseline

Capture the current state before changing dependencies. Separate changes to the logic engine from changes to the standard libraries.

**Tests first**

- [ ] Pin the SysON and Pilot revisions, JDK, Maven profiles, model and Pilot logic versions used by the baseline. Record the provenance of the target artifacts for both Beta 2 specifications. Keep the current build and the target versions distinct.
- [ ] Inventory implicit rules by clause, metaclass, operation and consumer. Record what the Pilot exposes before and after linking and transformation.
- [ ] Run the unchanged parser, linker and serializer suites, including parameterized cases. Record test identifiers, outcomes, exclusions, fixtures and pre-existing failures for each module. Identify tests and helpers that import Pilot classes for setup or cache management.
- [ ] Run all of `backend/application/syson-application/src/test/java` from a clean build. Record the Testcontainers setup for PostgreSQL and Elasticsearch where needed. Archive fresh Surefire reports, the command and the revision. Count every parameterized invocation separately.
- [ ] Record the behaviors protected by each application case. Measure the [full backend CI step](replacing_org_omg_sysml_logic.md#rebuilding-the-application-integration-suite), the application module and the slowest groups separately. Keep the baseline revision and fixtures available for comparison in package 21.
- [ ] Map application cases to their test classes and inputs. Distinguish new projects, historical SQL or JSON, mixed scenarios and tests without a project. Trace `@GivenSysONServer`, `@Sql`, `@SysONLibraryImportTestServer` and setup methods. Preserve the original fixtures for packages 19–21.
- [ ] For representative historical projects, record the persisted document and representation IDs, migration versions, domain URIs, access rights and dependency versions. Capture resolved targets and pre-existing diagnostics in the original application. Keep untouched copies for repeated runs.
- [ ] Capture JaCoCo reports, the metric, scope and observed rate for each textual module under the same configuration. Keep actual baseline rates separate from the minimums in `scripts/check-coverage.jsh`.
- [ ] Record all direct and transitive consumers of `syson-sysml-metamodel`, `syson-sysml-metamodel-edit` and `org.omg.sysml.logic` by module, profile and scope. Include test JARs, EMF Edit, coverage aggregation and runtime registrations.

**Validation**

- [ ] Document the commands and inputs needed to reproduce the baseline. Verify that a repeat run accounts for the same cases.
- [ ] Inventory both delegate families from the selected Ecore. Use the 328 properties and 70 operations in `0.64.0` as a starting point. Add overrides, generic behavior, utilities and direct callers.
- [ ] Assign each inventory entry to a work package and a test or planned test. Link the inventory and baseline evidence from the progress table.
- [ ] Map each legacy consumer to its replacement, responsible package and regression check, including the textual toolchain and its test setup.
- [ ] Preserve historical projects and library versions for package 20. Include a project with `http://www.eclipse.org/syson/sysml` in both the JSON `ns` map and `semantic_data_domain.uri`. Record the selected OMG model's `SysMLPackage.eNS_URI` (currently `https://www.omg.org/spec/SysML/20250201`).

### 02 Register delegates and isolate the two engines

Keep `org.omg.sysml.model` in the Pilot repository. Register the two new SysON modules in the Maven reactor.

| Module | Aggregator |
| --- | --- |
| `backend/metamodel/syson-sysml-logic` | `backend/metamodel/pom.xml` |
| `backend/tests/syson-sysml-logic-tests` | `backend/tests/pom.xml` |

**Tests first**

- [ ] Follow `syson-sysml-export` and declare `org.eclipse.syson:syson-tests` with Maven scope `test` in the logic module. Put both architecture classes under `backend/metamodel/syson-sysml-logic/src/test/java/org/eclipse/syson/sysml/logic/`.
- [ ] In `ArchitectureConstants.java`, import production classes under `org.eclipse.syson.sysml.logic..` with ArchUnit, excluding JARs and tests.
- [ ] In `CodingRulesTests.java`, extend `AbstractCodingRulesTests` and return the module constants from `getProjectRootPackage()` and `getClasses()`.
- [ ] Start the engines in separate JVMs. Check both factories, classpath isolation, initialization before the first object and repeated initialization.
- [ ] Exercise the comparison harness with an unimplemented rule, deliberately different results, a missing scenario and an initialization failure.

**Validation**

- [ ] Both modules build in the reactor. The inherited coding rules pass and ArchUnit actually scans the delegate factories. Architecture dependencies stay in test scope.
- [ ] SysON logic tests run without starting Spring or loading the Pilot logic JAR. An unimplemented rule reports the runtime metaclass and member when invoked.
- [ ] The comparator distinguishes mismatches, missing runs and errors. It uses identical model versions and inputs and matches corresponding objects across JVMs using stable scenario identifiers.

### 03 Names and polymorphic dispatch

Implement only the required behavior of `Element`, `ConjugatedPortDefinition` and `PortConjugation`.

**Tests first**

- [ ] In `ElementOperationsTests`, call `getName()` and `effectiveName()` on a concrete `Package` before and after a rename, then clear the name.
- [ ] In `ConjugatedPortDefinitionOperationsTests`, verify navigation to the original port. On the same conjugated object expect `~fuelPort`, then `~airPort`, then `null`.
- [ ] Exercise the typed API and reflective EMF access for both the property and the operation.

**Validation**

- [ ] Both entry points select the correct behavior by runtime type and share the computation without cascading delegate calls.
- [ ] Both engines exercise these scenarios. Check KerML `deriveElementName` and SysML §8.3.12.2, `ConjugatedPortDefinition::effectiveName`, independently.

### 04 Structure, membership and identity

Cover `Element`, `Relationship`, `Membership`, `OwningMembership`, `Namespace`, annotations, documentation and textual representations.

**Tests first**

- [ ] Create a detached object, attach it, move it and remove it. Distinguish ownership, membership, aliases and non-owning references.
- [ ] Check qualified names, escaping, paths, relationship ends, explicit IDs and absent IDs. Exercise non-resolving proxy reads where required.

**Validation**

- [ ] References point to the correct instances after moves. Pure reads leave identifiers, model content and proxies unchanged.
- [ ] Verify `eGet` and `eIsSet`, plus write and unset operations where supported. Reading an existing identifier requires no reflection into Pilot internals.

### 05 Derived collections and specialization relationships

Start with `Type`, `Feature`, `Specialization`, `Subsetting` and `Redefinition`. Apply the conditions of each rule to filtered collections and unions.

**Tests first**

- [ ] Separate explicit links, stored links marked `isImplied` and inferred links. Check the stored selection independently of the complete result of each getter.
- [ ] Mix an ordinary relationship, a subsetting, a valid redefinition and redefinitions with a different or missing source. Add and remove relationships and reassign their source.
- [ ] Read a list acquired before the mutation and verify its EMF contract. Iterate through it to trigger lazy computations.
- [ ] Fail the test if evaluating `ownedRedefinition` invokes `ownedSubsetting` or `ownedSpecialization`, including through `eGet` or `eIsSet` during iteration.

**Validation**

- [ ] Read `ownedRelationship` directly and select `Redefinition` instances whose specific end is the current object, without intermediate derived lists.
- [ ] Compare stored results with the Pilot. Check live lists versus snapshots, prescribed order, uniqueness and permitted changes against KerML §8.3.3.1.10 and §8.3.3.3.4. Repeat with the inference service in 10 and the domain rules in 11–15.

### 06 Graph traversal and type cycles

Introduce the common traversal mechanism alongside `Type::supertypes`, `allSupertypes` and `specializes`.

**Tests first**

- [ ] Alternate `supertypes(true)` and `supertypes(false)` on a non-conjugated type with one stored implied parent. Compare the Pilot result with KerML Beta 2 and record any discrepancy.
- [ ] Leave one parent unresolved. Traverse the remaining branches with the missing parent first and last. Verify that every reachable type on a valid path remains accessible.
- [ ] Cover an isolated type, a self-loop, a cycle A → B → C → A with a branch to D, a missing target, a diamond and a deep chain.
- [ ] Exercise conjugation and the inclusion or exclusion of implicit relationships. Repeat queries after a mutation and after an exception.
- [ ] Run the same queries on distinct models whose elements have identical names.

**Validation**

- [ ] Every query terminates and preserves reachable branches. `allSupertypes()` includes the starting type and each reachable type once. A diamond does not trigger a false cycle.
- [ ] Deep traversals avoid stack overflow. State is local to the calculation and released after success or failure. Each operation applies its own semantics on revisiting a state.

## Libraries and resolution

### 07 Catalog and load standard libraries

Start qualifying the source files alongside the first calculations. Inventory the historical projects identified in package 01.

Use the 36 `.kerml` files and 58 `.sysml` files in `SysML-v2-Pilot-Implementation/sysml.library`, their project descriptors and their dependencies.
The observed Pilot revision is `2026-10-obeo.1`, commit `e65e109149f45609ef81f8a3dfeeff54c2f26f17`.
The declared versions are `1.1.0-dev.20261001` and `2.1.0-dev.20261001`. Check the inventory and versions on every update.

**Tests first**

- [ ] Load both libraries from the JAR into two independent `ResourceSet` instances without starting the application or Spring, or requiring a local Pilot checkout.
- [ ] Check URIs, identifiers, cross-references, the exact metaclass of `Flows::messages`, `Base::Anything` and `Ports::Port`. Test missing references, unloading and isolation of mutable objects.
- [ ] Generate representative variants with and without stored implicit relationships from the same Pilot texts. Compare stored links, IDs and loading. Keep both inputs for the semantic checks in 10, the linker in 17 and migration in 20.
- [ ] Compare each historical catalog from 01 with both variants. Build the [reference mapping](replacing_org_omg_sysml_logic.md#mapping-standard-library-references) for 20. Distinguish resource-local IDs, `elementId` values and fragments for implied links. Include typed references and bare diagram IDs.
- [ ] Test an unchanged target, a move with the same ID, an incompatible type, a removal and an ambiguous match. Detect conflicting entries, a missing mapping file and unresolved historical IDs. Preserve the source data for individual review.

**Proposed preparation.** Use a separate generation tool to prepare resolved resources from the selected revision.
Keep it outside the runtime dependency graph. Building and running SysON must not require the local checkout or its ignored `output/` directory.
Keep the historical linker fixtures and application JSON libraries as regression references.

**Validation**

- [ ] The proposed `syson-sysml-libraries` module supplies a versioned catalog with documented provenance, license, versions and discrepancies. Resource generation is reproducible and preserves source texts, stable IDs and relative URIs.
- [ ] Logic unit tests can load the catalog. The library module has no dependency back to the logic, parser or linker. Check historical URIs and references during the transition.
- [ ] Rebuild both variants and compare the resulting identifiers and mappings. Link each unresolved case to a fixture and a decision entry for 20. Leave the storage decision open.

### 08 Namespaces and imports

Cover `Namespace`, `Membership`, `Import`, `Package`, aliases and local visibility before adding full inheritance.

**Tests first**

- [ ] Supply controlled inherited memberships for a name reachable only through an implied parent. Add a second explicit path and repeat with implied links excluded. Verify actual inheritance in 09 and inference in 10.
- [ ] Resolve simple, qualified, escaped and shadowed names, homonyms, private members and library references.
- [ ] Exercise transitive and circular imports. Distinguish a missing name from an ambiguous resolution.

**Validation**

- [ ] Verify target identity, visible memberships, exclusions and diagnostics. Circular imports terminate without hiding valid alternative paths.
- [ ] Basic lookups work independently of the application linker.

### 09 Inheritance, typing and redefinition

Extend `Type`, `Feature` and `Classifier` to cover typing, chaining, conjugation, inversion and type combinations.

**Tests first**

- [ ] Use controlled direct parents to check visibility and redefinition in a diamond with one implicit branch. Verify inherited members as well as reachable types.
- [ ] Give `Car` a resolved parent `Vehicle` and an unresolved second parent. Verify access to `Vehicle::engine`. Resolve the second parent and test a redefinition and an unrelated member named `engine` in separate scenarios.
- [ ] Let `B` specialize `A`, `C` specialize `B` and `D` specialize `C`. Have both `B` and `C` redefine `A::x`. Compare the members inherited by `D` with and without redundant implied links from `C` to `A` and from `D` to `B`.
- [ ] Exercise an anonymous redefinition, diamond inheritance, two paths with different visibility, a redefinition cycle, a feature chain, a conjugated direction and a type reachable by multiple paths.
- [ ] Vary exclusions and repeat reads after removing a parent.

**Validation**

- [ ] Verify inherited memberships, shadowing, types, directions and effective names on the same objects before and after mutation.
- [ ] Cycle detection respects the parameters of each operation. Reads do not create persistent relationships.

### 10 Semantic libraries and implicit specializations

Implement the shared service inside `syson-sysml-logic`. Resolve library targets, compute candidates and reduce redundant direct links by relationship kind. Use the package 06 traversal context for nested requests. Keep the rules for each metaclass in its domain package.

Packages 05–09 supply controlled inputs. Implement the minimal `Car :> Vehicle` rule here to test the service. Package 12 extends it to other part scenarios. Packages 11–15 own their metaclass rules, 16–17 test textual consumers and 19–21 test editing and persistence.

Recreate two package 01 scenarios with OMG objects. Check each contract against Beta 2 and the Pilot before adopting the historical expectation.

- In 11, `ImplicitParameterRedefinitionLibraryTests` expects some virtual redefinitions through `getOwnedRedefinition()`.
- In 14, `FeatureDeletionIntegrationTests.redirectThroughImplicitEntryAction` expects an implicit entry role through `getOwnedSpecialization()` while `getOwnedRedefinition()` is empty. Vary stored implied links in the user model independently of the library variant.

**Tests first**

- [ ] For `part def Vehicle; part def Car :> Vehicle;`, compare candidates, reduced direct links and reachable types. Verify that `Car` still reaches `Parts::Part` through `Vehicle`.
- [ ] Trigger a nested lookup during inference. Leave a target unresolved and verify that other determinable implicit links remain available. Complete linking and query the same objects again. Check for stale results, duplicates and writes to the model.
- [ ] Look up a standard type by qualified name in two contexts. Cover a missing type, a user-defined homonym, a pre-existing explicit specialization and an operation excluding implicit relationships.
- [ ] Traverse a cycle containing explicit and implicit links, then modify the model and repeat the query. Compare the two package 07 variants for duplicates.
- [ ] Replay the package 09 redefinition graph with the shared service. Compare the raw and reduced links, inherited memberships and resolution of `x` with the package 09 observations.

**Validation**

- [ ] Rerun the affected tests from packages 05–09 using the shared service and both library variants. Compare candidates, direct links, inherited members and name resolution with the Pilot at equivalent stages. Check Beta 2 and review discrepancies together.
- [ ] Verify that a read installs no persistent links and keeps no results between calls. Check that the traversal context is released after failures and that repeated paths through a diamond terminate.
- [ ] Targets belong to the correct context. There are no duplicate links, artificial cycles, mutations on read or dependencies on the Pilot cache.
- [ ] Unit tests access standard libraries at the language level. Record how each representation affects resolution and traversal for the migration checks in package 20.

## KerML and SysML domains

### 11 KerML behaviors, expressions and multiplicities

Cover `Behavior`, `Step`, `Function`, parameters, `Expression` and its specializations, `FeatureValue`, `MultiplicityRange`, metadata and evaluation.

**Tests first**

- [ ] Replay the seven positional parameter cases from `ImplicitParameterRedefinitionLibraryTests`. Mix explicit and inferred redefinitions and check the targets without modifying `ownedRelationship`.
- [ ] Test named arguments supplied in reverse declaration order. Check the parameter targets and repeat the test through the textual toolchain in package 17.
- [ ] Distinguish inputs, outputs and the result. Test missing, finite and unlimited bounds.
- [ ] Evaluate literals, references, invocations, chains, non-evaluable expressions and circular references. Exercise library functions on simple values and access metadata.

**Validation**

- [ ] Check each method's values, bounds, types, parameters and errors. Reading a model leaves its stored structure unchanged.
- [ ] Report any operation the Pilot does not support and check it independently against Beta 2. A missing result alone cannot count as a successful comparison.

### 12 SysML structure, usages and ports

Cover `Definition`, `Usage`, attributes, enumerations, occurrences, items, parts, variants, ports, typing and conjugation.
For large metaclasses, group scenarios by the dependencies of each rule.

**Tests first**

- [ ] Move a nested part between owners. Add and remove an explicit specialization and check which default links remain necessary.
- [ ] Build a definition with nested usages and move them. Exercise referential and composite usages, inherited and redefined usages, implicit values, conjugated ports and changes of direction.
- [ ] Run the `~TempPort` scenario on the OMG model.
- [ ] Compare stored `Feature::isVariable` with its redefinition by `Usage::mayTimeVary`. Record the derived result after changing the owning type. Give 20 examples where the old stored value agrees or conflicts with the derived result.

**Validation**

- [ ] Definitions, typed usages and derived subsets remain correct after edits. Conjugation points to the right original.
- [ ] Record the expected target for the textual round trip in 17 and the two application tests in 19.

### 13 Associations, connections, interfaces and flows

Cover `Association`, `Connector`, ends and chains, `Flow`, connections, interfaces, allocations and flow usages.

**Tests first**

- [ ] Check inferred subsetting on a flow end before and after adding an equivalent explicit link. Verify the target and absence of duplicate effective links.
- [ ] Exercise a binary connector, a chained end, an incomplete relationship, orientation, multiplicity and flows.
- [ ] For `Flows::messages`, characterize the Pilot's `abstract action` declaration, the type `Message`, links to `transfers` and `actions`, and both `source` and `target` with their redefinitions.
- [ ] Look for an implicit cycle between `messages` and `flows`. Record Pilot behavior and the Beta 2 expectation separately.

**Validation**

- [ ] Ends reference the expected objects and traversals terminate. Preserve the Pilot texts.
- [ ] Compare with SysML Beta 2 §8.3.16.3 and §9.2.9.2.5. Review and document any differences together. Give package 20 the expected target type for its historical reference test.

### 14 Actions, calculations, states and transitions

Cover actions, calculations, parameters, loops, conditions, sending and receiving, states, subactions, transitions and events.

**Tests first**

- [ ] Model the state before and after removal of an intermediate entry action, with and without stored implied links in the user model. Compare the implied target exposed by `ownedSpecialization` with the result of `ownedRedefinition` on the surviving action.
- [ ] With each library representation, check the number and identity of `this` features inherited by a substate and whether name resolution is ambiguous. Relate the results to packages 09 and 10.
- [ ] Vary parameter order and presence, source, trigger, guard and effect. Verify transition payloads and entry, do and exit roles.
- [ ] Change a target and test partially edited models with incomplete relationships.

**Validation**

- [ ] Reads return the correct objects in the specified order. They create no additional parameters or relationships.
- [ ] Model preparation is separate from the calculations performed during reads.

### 15 Constraints, requirements, cases, views and SysML metadata

Cover constraints, requirements, concerns, satisfaction, actors, stakeholders, objectives, use cases, analysis and verification cases, views, viewpoints, rendering and metadata.

**Tests first**

- [ ] Change a part usage from a requirement actor to a stakeholder. Check how the role affects its default specialization.
- [ ] Check constraint roles, subjects and actors, satisfied and verified requirements, included cases, selection of exposed elements and inheritance.
- [ ] Modify, remove and reinsert a relationship from each family.

**Validation**

- [ ] Derived collections and their specializations satisfy the applicable clauses and comparison scenarios.
- [ ] Reconcile the package 01 inventory with the actual tests. Verify coverage of every language delegate and specialization before closing 15. Track direct services in 16 and application consumers in 19.

## Integration and release

### 16 Replace direct calls to Pilot services

Work in the candidate build alongside packages 05–15 as each service becomes available. Keep the released application unchanged until 23.

**Tests first**

- [ ] Trace the implicit queries used by the linker and import services. Compare results at equivalent stages of resolution before switching each caller to the shared service.
- [ ] Characterize the type, feature, element, connector and library utilities, initialization and implicit specializations.
- [ ] Port the parser, linker and serializer test setup from `SysMLLogicStandaloneSetup` to SysON. Replace Pilot-specific helpers, including cache setup and teardown in `ProxyAndResolvedReferenceSerializationTest`. Verify fresh results after proxy mutations without introducing a cache.
- [ ] Cover parsing with inference disabled, proxy handling and HTML export of elements with and without identifiers. Include `HtmlTextOutputTest.reportsOnlyExistingElementIds`.

**Validation**

- [ ] Each consumer has a SysON implementation in the candidate build. `StoredModel.existingElementId` no longer reads a private Pilot field. Standalone tools still work.
- [ ] Examine imports, reflective loading and transitive dependencies for hidden use of the Pilot logic JAR. Verify all three textual test suites compile and initialize without that JAR before closing 16.

### 17 Verify the textual toolchain and libraries

Run available textual scenarios early. Preserve the package 01 cases, fixtures and assertions across the test setup changes in 16.

**Tests first**

- [ ] Link a reference that depends on an inferred parent. Serialize and reload it. Confirm the target and check that the serializer has not introduced an explicit specialization.
- [ ] Rerun every parser, linker and serializer suite on its historical corpus. Isolate engine changes from library changes, holding the model version constant where possible.
- [ ] Replay the reversed named arguments from package 11 through parsing, linking and serialization. Check that they still target the intended parameters after reloading.
- [ ] Test parsing, linking, serialization, reloading, diagnostics and partially resolved models. Round-trip the package 12 `~TempPort` text and verify that it resolves to the same single conjugated definition. Run the application tests in 19.

**Validation**

- [ ] All historical tests pass in each module without disabling tests, losing cases or weakening assertions. Compare case IDs and results with package 01.
- [ ] Verify each module meets or exceeds its package 01 JaCoCo rate under comparable conditions. Report any difference and agree on the response before changing a test, rule, resource or coverage scope.
- [ ] Exercise the toolchain with both package 07 variants. Record library-dependent results separately from engine changes. Identify remaining conversions between the two metamodels for removal in 19.

**Non-blocking measurements.** Compare parsing, context copying, resolution and serialization on the existing corpus.
Measure repeated reads after edits, deep traversals and list allocations. Report disruptive interactive slowdowns with a reproducer. Keep this release free of result caches.

### 18 Build the SysML EMF Edit module

Create `backend/metamodel/syson-sysml-logic-edit` in SysON and register it in `backend/metamodel/pom.xml` and root dependency management.
Package all existing SVG icons under `syson-sysml-logic-edit/src/main/resources/icons/`. Keep the old providers and their resources usable until their consumers migrate in 19. Complete the move when the old module is removed in 22.
Use EMF Edit, `org.omg.sysml.model` and `syson-sysml-logic`. Keep the logic and library modules independent of the Edit module.

**Tests first**

- [ ] Run `SysMLItemProviderImageTests` against the existing module. Inventory its `*ItemProvider` classes and SVG icons (currently 175 classes and 199 SVGs). Record each icon's relative path and checksum before the move. Map providers and icons to the selected OMG metaclasses.
- [ ] For each supported concrete OMG metaclass, adapt an instance using the new factory. Assert the expected provider and label. Resolve the expected icon from the packaged JAR and verify that the resource can be read.
- [ ] Check property descriptors and child creation where supported. Rename an element and verify its label and notifications, including undo and redo. Compare the results with the existing providers.

**Validation**

- [ ] Verify that every original SVG in `icons/full/obj16` and `icons/full/ovr16` has the same path and checksum in the new JAR. Check the new JAR in isolation so that legacy resources cannot mask missing icons.
- [ ] The new JAR contains the `*ItemProvider` classes, adapter factory, resource locator and `plugin.properties`. Tests run without either legacy module or Pilot logic.
- [ ] Account for every provider and icon in the inventory. Document and agree on any differences. Verify that the logic module still builds without the Edit module.

### 19 Migrate application consumers

Move all application consumers and their test infrastructure to `org.omg.sysml.model` and `syson-sysml-logic`. Use targeted tests on new projects to verify each migrated consumer. Reserve [historical project tests](replacing_org_omg_sysml_logic.md#application-integration-tests-and-project-migration) for 20.

**Tests first**

- [ ] Compile all application tests against the OMG model. Inventory failures in shared helpers, factories, imports, casts and assertions. Port the helpers from the old metamodel test JAR first. Preserve the intent of each assertion and review any change in expected behavior together.
- [ ] Start Spring with the new delegates and Edit providers. Create a blank project as in `ImportSysMLModelTest`, import a model, edit, save and reopen it in a fresh context. Check object identity within a context and stable IDs across reloads.
- [ ] Run `ImportSysMLModelTest.checkConjugatedPortCreation` and `ImportExportTests.checkConjugatedPortUse` on blank projects. Check the single `~TempPort` target and exported text against 12 and 17.
- [ ] Delete the intermediate entry action from the package 14 scenario in a new project. Check the surviving role with and without stored implied links. Keep the original SQL-backed test for 20.
- [ ] Edit `Car` while its second parent is unresolved. Verify that `Vehicle::engine` remains visible and the unresolved reference has a diagnostic. Resolve the parent and check that the inherited members and diagnostics refresh without reopening the project.
- [ ] Exercise the same project through creation, EMF editing, validation, search, the explorer, forms, tables, diagrams, textual editing and the REST API. Check identifiers, labels, references, notifications and undo/redo.
- [ ] Test persistence and snapshots for a new project using the OMG package. Exercise import, editing and export on the same metamodel and verify reference identity within each context.
- [ ] Verify that `SysMLv2EMFConfiguration` registers the new factory and `SysMLv2LabelService` resolves labels and icons via that factory. Rerun `SysMLItemProviderImageTests` and `SysMLv2EditServiceTests` on OMG objects.
- [ ] Cover shared fixtures previously supplied by the metamodel test JAR and standalone tools.
- [ ] On a new project, trace the load and save paths for documents, published dependencies, domain URIs, representation metadata and content. Identify early writes, persistence filters and migration hooks. Trace the read-only lookup in `EditingContextSearchService.findById`. Identify where the system can commit migration after checking project access and before exposing the context. Keep the system write separate from user edit permissions. Verify the catalog is available before loading user resources.

**Validation**

- [ ] Services, views, APIs, persistence and tests use the OMG types and SysON logic. Replace legacy factories, package registrations, providers and test utilities. Switch `syson-application-configuration`, `syson-starter`, `syson-sysml-validation` and all other Edit consumers to `syson-sysml-logic-edit`.
- [ ] Remove import and export projections between the two metamodels. Keep the historical data migration path in package 20.
- [ ] All application tests compile. The targeted consumer tests and the package 17 suites pass. Verify that only the comparison harness invokes Pilot logic and measure interactive refresh latency.
- [ ] Record the revision, startup command and passing tests for creating, editing, saving and reopening a new project. Use this build for package 20.

### 20 Migrate existing projects automatically on open

Use the build from 19, the untouched [historical fixtures](replacing_org_omg_sysml_logic.md#application-integration-tests-and-project-migration) from 01 and the mappings from 07. Follow the [migration design](replacing_org_omg_sysml_logic.md#automatic-migration-on-opening-a-project). Keep the original application and data available for comparison.

**Tests first**

*Load historical documents*

- [ ] Open a legacy project without issuing an edit or save. As soon as opening succeeds, use a separate database transaction to verify the migrated documents, domains, diagram metadata, content and migration versions. Close immediately and reopen twice. Assert that neither reopen writes migration data.
- [ ] Start with `SysONExplorerTests` and `GeneralView-Empty.sql`. Verify document loading, type resolution and library lookup before checking the UI. Exercise every historical fixture from 01 through the application path. Include pre-2025 IDs, a recently migrated project and a native OMG control.
- [ ] Test `MigrationParticipantService.isSysMLResource` and type lookup with SysML first, second, under another prefix and absent. Include unrelated text containing the old URI. Recognize both metamodels and convert only legacy bindings before EMF resolves types.
- [ ] Test old, missing and current migration markers. Preserve the order of earlier document and diagram participants. Include a project whose documents and representations have different migration versions. Verify a native document can still contain a historical library reference.
- [ ] Compare document IDs, object IDs, SysML IDs, imported status, annotations and unnamed objects without loading legacy classes. Exercise the package 12 `isVariable` cases with the value present and absent. Review conflicts before discarding any stored value.

*Resolve model and diagram references*

- [ ] Extend `StandardLibrariesIdsMigrationParticipantTest` without rewriting its SQL. Follow `ScalarValues::String` from the typed `kermllibrary` URI and `Actions::Action::start` from the diagram ID through the 2025 mapping to the selected catalog. Test both old IDs and already converted IDs.
- [ ] Use two linked documents and two diagrams. Leave one diagram unopened until after the migration commits. Inspect its persisted targets before displaying it. Check cross-document links, representation metadata, root and nested targets. Include a moved resource, a typed reference to `Flows::messages`, an ambiguous ID and an existing unresolved reference.
- [ ] For every missing or incompatible target from 07, record the affected references, alternatives and agreed rule in [the decision log](#discrepancies-and-migration-decisions). Test the old target and an unaffected neighbor first. Apply the rule automatically on open.
- [ ] Include the removed `TransitionPerformances` binding `a34c8840-7e78-513d-9f3e-cbb76be60b1f` from Pilot commit `127fe0b2d`. Verify that no default value silently replaces the old `BindingConnector`.
- [ ] Test a persisted reference to an implied library element against both variants from 07. Separately run both parameters of `FeatureDeletionIntegrationTests.redirectThroughImplicitEntryAction` with `SysMLv2-SimpleProject.sql`. Save and reopen after deletion. Verify the surviving role and absence of duplicate stored links.

*Preserve user libraries and access rights*

- [ ] Extend `SysONLibraryImportByCopyTests` and `SysONLibraryImportByReferenceTests` with historical inputs. Preserve local edits in a copy. For a reference, retain the dependency and one `LibraryMetadataAdapter` per linked resource with the correct namespace, name and version. Check the published source remains unchanged in both cases.
- [ ] Open two dependencies sharing a third library. Verify a single resource for each document ID in the context. Reopen in a separate context and check that no mutable object crosses contexts.
- [ ] Make an authorized reader the first user to open a legacy project. Verify the migration is committed from a separate transaction before any editor opens it. Check unchanged permissions, disabled editing in the UI and rejection of an edit through the API. Reopen as an editor and verify normal editing without a second migration.
- [ ] Attempt the first open without project access. Verify that access is denied and no migration starts.
- [ ] Open a project containing a writable document and a protected legacy document. Verify that migration commits the writable changes and preserves the protected bytes, cross-references, domain lookup and publishing eligibility. Reopen with read-only access and check that permissions and persisted content remain unchanged.

*Verify atomic migration and recovery*

- [ ] Fail the second document load after the first succeeds. Repeat with a previously valid library reference that migration cannot resolve. For both writable and read-only requests, verify that opening fails through the UI and API. No partial editing context or recovered copy is accessible. Check that the error identifies the project, failing step and affected resource.
- [ ] As a control, open a project with an already unresolved reference. Verify that migration preserves its diagnostic and the project remains usable with its original access rights.
- [ ] Fail serialization of the second document during opening, then separately force a transaction rollback at commit. Both attempts must fail before the UI or API receives a usable project. Verify that both original documents remain intact. As a control, deliberately delete a document after a successful migration and verify the deletion persists.
- [ ] Start two simultaneous opens of the same legacy project, one as a reader and one as an editor. Check that each receives the correct permissions. Verify a single committed conversion, consistent targets and no stale writes. Check that opening a native project performs no migration write.
- [ ] Interrupt a diagram update between metadata and content writes. Verify all persisted data and version markers remain consistent with the original. Retry on the same input and compare with a clean migration.
- [ ] Exercise undo and redo. Extend `SysONEditingContextSnapshotServiceTests` to restore twice after migration. Check adapter counts, library targets and namespace resolution against the restored resources with migration participants disabled.

**Validation**

- [ ] Verify that each successful migration is durable before the first edit. Then inspect models and diagrams, edit, save and reopen twice in fresh contexts. Compare the package 01 inventory with the result, allowing only approved transformations and deliberate edits. Preserve pre-existing diagnostics without introducing new broken references.
- [ ] Verify converted JSON `ns` bindings and the aggregate `semantic_data_domain.uri` set in storage. Test a stale domain entry with already converted JSON. Preserve unrelated domains. Reopening converted documents performs no second conversion. Protected documents and referenced publications remain unchanged even when a reader triggers migration.
- [ ] Reconcile every removal or incompatible change with an agreed decision and passing regression test. Compare the two catalog variants using the results from 07, 10, 17 and 20. Record the chosen representation, revision and mappings. Rerun the migration checks with the selected catalog.
- [ ] After each failed open, verify that persisted project data is unchanged and no failed context is reused. Correct the cause and retry from the original input. Compare with a clean migration.
- [ ] Demonstrate that no failed migration commits partial changes. Record the transaction boundary for documents, domains, dependencies and representations, including writes during initialization. Verify recovery independently of editing snapshots.
- [ ] Report first-open migration time separately from subsequent opens on the same project. Flag disruptive delays without setting a release threshold.
- [ ] Link each fixture, source and target version, test command, comparison result and decision to the package 20 evidence. Hand the passing build and selected catalog to 21.

### 21 Rebuild and validate the application integration suite

Build a compact suite one group at a time. Keep the application tests ported in 19 runnable on the package 20 build as a temporary reference. Use the actual package 01 invocations for the coverage map. The [1,282 cases observed in CI](replacing_org_omg_sysml_logic.md#rebuilding-the-application-integration-suite) are historical context. Only application integration tests are eligible for replacement.

**Proposed first group.** In `GVCompartmentItemInheritanceTests` (112 cases), measure setup, project loading and diagram operations separately. Try faster tests for isolated language rules. Retain integration checks for graphical tools, inherited nodes and edges.

**Tests first**

- [ ] Retain the package 20 checks for a reader opening first, denied access without migration, immediate persistence without edits, refusal to open on failure, rollback and successful retry. Keep the incomplete-model control.
- [ ] Keep both entry-action deletion cases in the coverage map, with and without stored implied links in the user model. Use the library catalog selected in 20. Verify the target after save and reload before retiring any reference case.
- [ ] Run the entire ported reference suite from a clean build without filters before replacing any group. Use the package 01 environment and unchanged historical fixtures. Archive the command, revision and fresh Surefire reports.
- [ ] Compare every case and parameterized invocation with package 01. Investigate missing, skipped, renamed or failing cases. Separate setup and migration failures from failures in application behavior.
- [ ] Reproduce each failure with the smallest relevant test. Review behavioral differences together before changing expectations. Fix the cause and rerun the affected group.
- [ ] For each group, link the original case IDs and parameters to the behaviors they protect. Identify which cases to keep, combine or replace with unit, component or integration tests. Keep real project loading and migration checks on unchanged historical data.
- [ ] Write the replacement tests first. Run them alongside the reference group on equivalent inputs. Check that the replacements fail on the relevant known defects or a controlled regression and pass on the corrected build.
- [ ] Before retiring an integration case, link its passing replacements and comparison results. Keep it active until the evidence is complete and discrepancies are resolved together. Preserve a runnable copy of the full reference suite for the final timing comparison.

**Track each group across sessions**

Assign each baseline invocation to one group. Track how many original cases have verified coverage, including cases kept unchanged. Link to the test mapping, revision, before and after timings, failures, skips and comparison reports.

| Test group | Status | Verified / original cases | Blocker and evidence |
| --- | --- | --- | --- |
| Startup, new projects, persistence and snapshots | Pending | — | — |
| Import, export, textual editing and serialization | Pending | — | — |
| Libraries, cross-document references and migrations | Pending | — | — |
| Explorer, forms, search, validation and APIs | Pending | — | — |
| Diagrams, tables, editing commands and undo/redo | Pending | — | — |
| Remaining module tests identified in 01 | Pending | — | — |

**Validation**

- [ ] Every original behavior has a passing retained test or a verified replacement. Run the compact suite and all supporting tests without filters. Check for unexplained omissions, skips, weaker assertions or preconverted historical fixtures.
- [ ] Run the accepted suite and the saved reference suite separately against the same application code on equivalent CI runners. Report changes in backend build time, module time and test group duration separately. Exclude temporary side-by-side runs from the final timing comparison. Record the results even if runtime increases. No timing threshold blocks acceptance.
- [ ] Resolve every discrepancy together and link each decision to its regression test. Attach full Surefire reports and compare JaCoCo coverage separately. Record the passing revision before removing either legacy module.

### 22 Remove both legacy modules and verify dependencies

**Tests first**

- [ ] Add a build check that rejects `syson-sysml-metamodel`, its test JAR and `syson-sysml-metamodel-edit` in every module. Reject `org.omg.sysml.logic` everywhere except `backend/tests/syson-sysml-logic-tests`.
- [ ] Verify the check catches direct, transitive and test-only dependencies, including a dependency leaking through the comparison module. Check build profiles and the coverage aggregator.
- [ ] Run the historical project fixtures without legacy classes on the classpath. Ensure the comparison module can still run each engine in isolation.

**Validation**

- [ ] Delete `backend/metamodel/syson-sysml-metamodel-edit` and `backend/metamodel/syson-sysml-metamodel`. Remove both reactor entries, managed dependencies, test artifacts and obsolete coverage references. Update `syson-test-coverage` and `scripts/check-coverage.jsh` for both `syson-sysml-logic` and `syson-sysml-logic-edit`. Verify only the new Edit module supplies the migrated icons.
- [ ] Build the full reactor from a clean checkout with a fresh Maven repository. Reconcile all resolved dependency trees with the package 01 inventory. No module resolves either retired SysON artifact in any scope. Only `syson-sysml-logic-tests` resolves `org.omg.sysml.logic`.
- [ ] Inspect the packaged application for legacy classes and registrations. Verify that it contains `org.omg.sysml.model`, `syson-sysml-logic`, `syson-sysml-logic-edit` and the library catalog selected in 20. After deletion, rerun the suite accepted in package 21, its supporting tests, the textual toolchain and migration tests without filters. Attach the reports.

### 23 Switch production over once

Include automatic migration in the release decision. Track a defect shared by several packages once and link each affected package to it.

**Tests first**

- [ ] Start the candidate application and standalone tools without `syson-sysml-metamodel`, `syson-sysml-metamodel-edit` or `org.omg.sysml.logic`. Open a historical project first as a reader. Verify the migration is committed and editing remains disabled. Close the project, reopen it as an editor and create a new project. Check labels and icons in the explorer and diagrams. Edit both projects, resolve standard library references, export and reopen.
- [ ] Inspect Maven dependencies and the packaged application. Verify that the comparison module can still launch the isolated Pilot JVM.
- [ ] Rehearse recovery on a copy using the original application, libraries and pre-migration data. Reopen the package 20 multi-document project and compare its documents, dependencies and diagram targets with the package 01 baseline.

**Validation**

- [ ] Verify every delegate method has dedicated tests and all discrepancies have agreed resolutions and regression tests.
- [ ] Confirm the accepted application suite, supporting tests, complete textual toolchain suites and migration tests pass and every [release criterion](replacing_org_omg_sysml_logic.md#proposed-acceptance-criteria) is met.
- [ ] Verify rollback restores a consistent application version, library catalog and dataset. Reverting the binary alone cannot guarantee this.
- [ ] Release the migrated application, new engine, EMF Edit module, standard libraries and project migrations together. Record the released revision and the package 22 dependency evidence.
