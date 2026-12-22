# Choosing a model for the SysON logic migration

This personal guide accompanies the [replacement design](replacing_org_omg_sysml_logic.md) and the [TDD roadmap](sysml_logic_tdd_roadmap.md). Keep progress, evidence and decisions in the roadmap.

**Start with GPT-6.2 Sol Medium for package 01.** For later sessions, choose a model for the next task. Even in the four packages where I would use Astra High, most sessions can run at Medium.

## Choose a model for the next task

| Model | When to use it | When to switch |
| --- | --- | --- |
| GPT-6.2 Sol Medium | The expected result is clear. Collect evidence, write a test for an agreed case, repeat a proven change or run a suite. | Move to Astra Medium when a reproducible failure requires tracing several components or interpreting a specification clause. |
| GPT-6.3 Astra Medium | Derive expected behavior from KerML 1.1 Beta 2 or SysML 2.1 Beta 2, implement a metaclass rule or diagnose an integration failure. | Return to Sol when a test and a working example define the remaining work. Use Astra High for unresolved interactions between rules or risks to existing data. |
| GPT-6.3 Astra High | Resolve a specific design question about traversal, inheritance, implicit links or safe migration. Supply a minimal example and the competing interpretations. | Stop once the alternatives, risks and distinguishing tests are clear. Agree on any disputed behavior before continuing at Medium. |

These are starting recommendations based on the work involved. No comparative benchmark has been run on this repository. The table assigns six main tasks to Sol Medium, thirteen to Astra Medium and four to Astra High. Those counts do not estimate session time or cost.

## Foundations and libraries

| Work package | Model for the main task | How to split the work |
| --- | --- | --- |
| [01 Establish the functional baseline](sysml_logic_tdd_roadmap.md#01-establish-the-functional-baseline) | Sol Medium | Pin revisions and profiles, inventory delegates and capture unchanged test and coverage reports. Ask Astra Medium to investigate a baseline that cannot be reproduced. |
| [02 Register delegates and isolate the two engines](sysml_logic_tdd_roadmap.md#02-register-delegates-and-isolate-the-two-engines) | Astra Medium | Design delegate registration and prove the Pilot and SysON JVMs are isolated. Use Sol for Maven setup, `ArchitectureConstants` and `CodingRulesTests`. |
| [03 Names and polymorphic dispatch](sysml_logic_tdd_roadmap.md#03-names-and-polymorphic-dispatch) | Sol Medium | Test `~fuelPort`, renaming and missing names through typed getters and `eGet`. Ask Astra Medium if runtime dispatch differs. |
| [04 Structure, membership and identity](sysml_logic_tdd_roadmap.md#04-structure-membership-and-identity) | Sol Medium | Write ownership, membership and identity tests. Ask Astra Medium if mutation changes which object a reference resolves to. |
| [05 Derived collections and specialization relationships](sysml_logic_tdd_roadmap.md#05-derived-collections-and-specialization-relationships) | Astra Medium | Specify which relationships each collection exposes. Use Sol to implement direct filters over `ownedRelationship` once order, duplicates and implied links are covered. |
| [06 Graph traversal and type cycles](sysml_logic_tdd_roadmap.md#06-graph-traversal-and-type-cycles) | **Astra High** | Design traversal state that distinguishes cycles from diamonds and preserves valid exits. Use Astra Medium to implement it and Sol to exercise the agreed graph cases. |
| [07 Catalog and load standard libraries](sysml_logic_tdd_roadmap.md#07-catalog-and-load-standard-libraries) | Astra Medium | Compare library loading in isolated resource sets with and without stored implied links. Use Sol to inventory Pilot sources and verify checksums. Keep the storage choice open through 10 and 20. |
| [08 Namespaces and imports](sysml_logic_tdd_roadmap.md#08-namespaces-and-imports) | Astra Medium | Work out visibility, ambiguity and circular imports. Use Sol for test variants once lookup precedence is clear. |
| [09 Inheritance, typing and redefinition](sysml_logic_tdd_roadmap.md#09-inheritance-typing-and-redefinition) | **Astra High** | Resolve how exclusions, redefinitions and typing interact across multiple inheritance paths. Use Astra Medium for individual operations once the expected identities are clear. |
| [10 Semantic libraries and implicit specializations](sysml_logic_tdd_roadmap.md#10-semantic-libraries-and-implicit-specializations) | **Astra High** | Design candidate reduction and nested queries in the shared service. Use Astra Medium for individual rules and Sol for agreed regression cases. |

## KerML and SysML domains

| Work package | Model for the main task | How to split the work |
| --- | --- | --- |
| [11 KerML behaviors, expressions and multiplicities](sysml_logic_tdd_roadmap.md#11-kerml-behaviors-expressions-and-multiplicities) | Astra Medium | Trace positional parameters, expressions and multiplicities. Use Sol for permutations of named and positional arguments. |
| [12 SysML structure, usages and ports](sysml_logic_tdd_roadmap.md#12-sysml-structure-usages-and-ports) | Astra Medium | Check how definitions and usages affect conjugated ports. Use Sol to reproduce `~TempPort` at the model level. |
| [13 Associations, connections, interfaces and flows](sysml_logic_tdd_roadmap.md#13-associations-connections-interfaces-and-flows) | Astra Medium | Trace flow ends, associations and redefinitions. Bring in Astra High if the `Flows::messages` discrepancy affects inherited targets across domains. |
| [14 Actions, calculations, states and transitions](sysml_logic_tdd_roadmap.md#14-actions-calculations-states-and-transitions) | Astra Medium | Resolve entry roles, state transitions and inherited `this`. Use Sol to test edits and deletions against agreed outcomes. |
| [15 Constraints, requirements, cases, views and SysML metadata](sysml_logic_tdd_roadmap.md#15-constraints-requirements-cases-views-and-sysml-metadata) | Astra Medium | Map each domain rule to observable behavior. Use Sol for metaclass tests that follow an established pattern. |

## Integration and release

| Work package | Model for the main task | How to split the work |
| --- | --- | --- |
| [16 Replace direct calls to Pilot services](sysml_logic_tdd_roadmap.md#16-replace-direct-calls-to-pilot-services) | Astra Medium | Choose replacements for direct and reflective Pilot calls. Use Sol to inventory callers and apply reviewed substitutions. |
| [17 Verify the textual toolchain and libraries](sysml_logic_tdd_roadmap.md#17-verify-the-textual-toolchain-and-libraries) | Sol Medium | Run every original parser, linker and serializer case using the setup ported in 16. Compare outcomes and coverage with 01. Ask Astra Medium to isolate the first phase where results differ. |
| [18 Build the SysML EMF Edit module](sysml_logic_tdd_roadmap.md#18-build-the-sysml-emf-edit-module) | Sol Medium | Package existing icons, check paths and checksums in isolation and adapt item providers following a verified example. Ask Astra Medium about provider dispatch or registration failures. |
| [19 Migrate application consumers](sysml_logic_tdd_roadmap.md#19-migrate-application-consumers) | Astra Medium | Migrate one representative consumer end to end and verify the blank-project `~TempPort` tests. Use Sol to repeat the conversion across similar consumers. |
| [20 Migrate existing projects automatically on open](sysml_logic_tdd_roadmap.md#20-migrate-existing-projects-automatically-on-open) | **Astra High** | Use High to review [partial writes and recovery](replacing_org_omg_sysml_logic.md#failure-and-recovery). Use Astra Medium for individual mapping rules and Sol for fixture comparisons and repeated opens on copies. |
| [21 Rebuild and validate the application integration suite](sysml_logic_tdd_roadmap.md#21-rebuild-and-validate-the-application-integration-suite) | Astra Medium | Identify distinct user behaviors and assess replacement coverage. Use Sol to compare each replacement group with the ported reference suite, map cases and record CI timings. |
| [22 Remove both legacy modules and verify dependencies](sysml_logic_tdd_roadmap.md#22-remove-both-legacy-modules-and-verify-dependencies) | Sol Medium | Remove both legacy modules after validation. Inspect Maven graphs and packaged artifacts. Only `syson-sysml-logic-tests` may retain `org.omg.sysml.logic`. |
| [23 Switch production over once](sysml_logic_tdd_roadmap.md#23-switch-production-over-once) | Astra Medium | Review the evidence for a single release and rehearse recovery. Use Sol for smoke tests. Escalate to Astra High if application, library and data versions cannot be restored together. |

## Example session sequence for package 10

1. **Sol Medium** inventories the rules for `Car :> Vehicle` and prepares a minimal model with and without stored implied links.
2. **Astra Medium** traces the Beta 2 clauses and distinguishes expected candidates, direct parents and reachable types. Compare observable results with the Pilot. Record any discrepancy for joint review.
3. **Astra High** works through the narrow design question. How can a nested query reduce redundant links while retaining a valid exit from a cycle, without a cache or writes to the model?
4. **Sol Medium** writes the agreed tests first and confirms that they fail for the expected reason. Include a mutation and an unresolved target that later resolves.
5. **Astra Medium** implements the shared behavior using the traversal context from package 06. **Sol Medium** reruns packages 05–09 against the service and records the evidence.

## Resume with a different model

Every model follows the same [TDD and discrepancy rules](sysml_logic_tdd_roadmap.md#rules-for-every-work-package). Use the [latest handoff](sysml_logic_tdd_roadmap.md#resume-here) and the [session log](sysml_logic_tdd_roadmap.md#session-log) to keep the next request short. Copy the following prompt and fill in the brackets.

> Resume package [number] at [unchecked task]. Read the latest handoff and the linked evidence for [revision or files]. Reproduce [result] with [command]. Work only on [next test or decision]. If [specific uncertainty] arises, preserve the smallest reproducer and stop for review. Update the roadmap with the verified result and next action.
