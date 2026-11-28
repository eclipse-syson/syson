# syson-sysml-sync

Compares and merges versions of SysML documents expressed in the SysON runtime metamodel (`org.eclipse.syson.sysml`),
with [EMF Compare](https://github.com/eclipse-emf-compare/emf-compare).

The main client is the textual editing of SysON models (see
[ADR-004](../../../doc/adrs/004_safely_reconciling_sysmlv2_textual_edits_with_concurrent_model_changes.adoc)): a user
edits a document as text while other users keep changing the model, and saving must merge the text edits into the
model without losing the concurrent changes.

## Three versions

| Version   | Meaning                                                                 | Example                          |
|-----------|-------------------------------------------------------------------------|----------------------------------|
| `origin`  | The documents both other versions derive from.                          | The model when the draft started |
| `current` | The documents receiving the merge, changed concurrently since `origin`. | The live model, edited by Bob    |
| `draft`   | The documents whose changes are merged into `current`.                  | The text edited by Alice         |

Each version is a list of document resources; versions of the same document have the same resource URI. The resources
are neither moved nor copied, and `current` is modified in place: the elements that are kept retain their identity and
identifiers, so representations built on them stay valid.

## Usage

```java
SysMLMergePreparation preparation = new SysMLThreeWayMerger().prepare(origin, current, draft);
if (preparation.isBlocked()) {
    // preparation.blockingDiagnostics() tells why; nothing was modified.
}
SysMLMergeSession session = preparation.session().orElseThrow();

// 1. Detect: every change of both sides, and the overlapping ones as conflicts.
List<SysMLChange> changes = session.changes();
List<SysMLConflict> conflicts = session.pendingConflicts();

// 2. Merge every draft change that neither conflicts nor depends on a conflict.
SysMLMergeReport report = session.mergeNonConflictingChanges();

// 3. Send one decision per conflict, in one or several calls.
report = session.resolve(List.of(
        new SysMLConflictDecision(conflicts.get(0).id(), ConflictResolution.TAKE_DRAFT),
        new SysMLConflictDecision(conflicts.get(1).id(), ConflictResolution.KEEP_CURRENT)));

report.isComplete(); // true once no conflict is pending and no draft change is blocked
```

- Changes made identically on both sides are not conflicts.
- A draft change that depends on a pending conflict is reported as `blocked`. So is the draft deletion of the content of
  an element whose own deletion is in conflict: it follows the decision taken on that element.
- `KEEP_CURRENT` discards the draft changes of the conflict, and the draft changes requiring them. `TAKE_DRAFT` applies
  them, overriding the concurrent changes.
- A batch of decisions naming an unknown or already settled conflict is rejected as a whole: nothing is applied and
  `report.rejectedDecisions()` tells why. So is a batch taking the draft of a conflict whose draft changes require
  those of another pending conflict, unless that conflict takes the draft in the same batch.
- The API reports invalid input in its results instead of throwing, as the rest of SysON does.

## Matching

Textual imports create elements with new `elementId`s, so elements are matched by their content and place, document by
document (`compare` package). Generated identifiers and the features computed by derived redefinitions, such as
`OwningMembership.memberName`, are ignored (`SysMLFeatureFilter`).

Two-way comparisons use EMF Compare's content hash matcher (`SysMLContentHasher`, `SysMLWeightProvider`).

Three-way comparisons relate the versions through the SysML structure (`SysMLStructuralMatcher`), the way a reader
relates two versions of a text:

- a named element is matched by its metaclass and path of names, or, once moved, by its name when it is the only
  element of its metaclass with that name;
- a membership follows the element it owns, whatever its position among the members;
- an anonymous element, such as a value, a typing or a transition, is matched by its content among its siblings, or
  when it is the only one of its metaclass at that place. This also matches an element renamed on one side;
- two additions made on both sides at the same place are never paired.

The session then treats as one change the parts of a value or multiplicity, and the parts of a draft deletion. Changes
made on both sides to the same value or multiplicity conflict, and a deletion is merged, kept pending or discarded as a
whole.

### Known limitations

- The spellings and keywords recorded by the import of the draft (reference names, optional keywords such as `first`)
  are not carried by a merge: merged references are named as SysON names them. Unchanged elements keep their own.
- `origin` and `current` are matched by structure, even when `origin` is a snapshot sharing identifiers with `current`.
- Anonymous siblings of the same metaclass that are both edited, such as two transitions changed at once, are seen as
  deleted and added.

## Tests

The tests import `.sysml` fixtures into the SysON runtime metamodel with `SysMLParsingService`, against the standard
libraries, and serialize the results with `SysONTextSerializer`. Every fixture is valid SysML v2. Every merged model
must also be imported again without diagnostics, every element kept by the merge must keep its identity, and no
reference may lead to another version.

- `twoway/cases`: two versions of documents covering requirements, ports and interfaces, actions, states, values with
  units, enumerations and multiplicities, specializations, packages and imports, reordering and comments, flows,
  constraints and calculations, use cases.
- `threeway/scenarios`, `threeway/project`: concurrent editing sessions that merge without decision, including a
  larger vehicle model and a project of two documents.
- `threeway/conflicts`: one conflict per case (same value, multiplicity, retyping, deletion against edition or new
  reference, same-name additions, concurrent moves) with the expected model for each decision.
- `threeway/origin|alice|bob|expected`: the step-by-step use of the session API.
