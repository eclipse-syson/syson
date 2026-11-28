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

## Wording of merged changes

When SysON imports a document, it records how the user wrote it, so that exporting the model gives the same text back:

- which of the equivalent keywords were used, such as `specializes` or `:>`, `defined by` or `:`, `subsets` or `:>`;
- how references were spelled, such as `kitchen::oven` where SysON would write `Kitchen::kitchen::oven`.

These records are EMF adapters on the imported elements (`KeywordAdapter`, `ImportedReferenceText`), not model
content, so EMF Compare does not copy them: an element created by a merge has none, and a reference changed by a merge
drops its own. Without more, the lines Alice just wrote come back reworded when she opens the document again, which is
confusing in a text editor and makes her next changes noisy. For example, Alice adds to the draft:

```sysml
part def Fridge specializes Appliance;
part fridge defined by Fridge;
comment about kitchen::oven /* Check the door seal. */
```

Merged as is, SysON would export:

```sysml
part def Fridge :> Appliance;
part fridge : Fridge;
comment about Kitchen::kitchen::oven /* Check the door seal. */
```

The session therefore carries the draft wording over to what each merge step brings into the current model
(`SysMLDraftWording`, with `ImportedText` from `syson-sysml-metamodel-services`):

- an element created by the merge gets the keywords of the draft element it was copied from;
- a reference set by the merge to the draft targets gets the draft spelling. A spelling names all the targets of a
  reference, so it is not carried while only some of them are merged.

Everything else keeps the wording of the current model, including the changes a `KEEP_CURRENT` decision keeps. A
carried spelling is safe even if Bob changed the model meanwhile: the serializer only writes a spelling that still
designates its target, and computes a name otherwise, for instance after Bob renamed `kitchen` or removed the import
Alice's short name relied on.

### Known limitations

- A change of wording alone, such as replacing `:>` by `specializes` without changing the model, is not a model change
  and is not merged. Neither are keyword changes on an element that existed before the draft.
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
- `threeway/wording`: merged draft changes exported as Alice wrote them (new elements, retyping, verbose keywords,
  conflict decisions), and her spellings giving way once Bob renamed their target or removed their import. These
  cases compare the exported text line for line; the others compare models.
- `threeway/origin|alice|bob|expected`: the step-by-step use of the session API.
