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
| `origin`  | The documents both other versions derive from.                          | The snapshot the text came from  |
| `current` | The documents receiving the merge, changed concurrently since `origin`. | The live model, edited by Bob    |
| `draft`   | The documents whose changes are merged into `current`.                  | The text edited by Alice         |

Each version is a list of document resources; versions of the same document have the same resource URI, and the three
versions must hold the same documents: a document missing from the draft would read as deleted by it. The resources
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
  them, undoing the concurrent changes, which the report lists as `overridden`: taking the draft over a concurrent
  deletion restores the whole deleted element.
- A batch of decisions naming an unknown or already settled conflict is rejected as a whole: nothing is applied and
  `report.rejectedDecisions()` tells why. So is a batch taking the draft of a conflict whose draft changes require
  those of another pending conflict, unless that conflict takes the draft in the same batch.
- The API reports invalid input in its results instead of throwing, as the rest of SysON does.

## Merging the text of a textual editor

`SysMLTextualDraftMerger` is the entry point for the textual editor of SysON (see ADR-004): it takes the snapshot of
the project taken when the editor showed the document, the editing context's resource set, the text originally
displayed and the new text of the document.

```java
SysMLTextualDraftMerger merger = new SysMLTextualDraftMerger(parser); // SysON's parsing service, see SysMLDraftParser
SysMLMergePreparation preparation = merger.prepare(snapshot, editingContextResourceSet, documentUri, baseText, text);
if (preparation.isBlocked()) {
    // Syntax errors, unresolved references...: show preparation.blockingDiagnostics(), keep the draft.
} else {
    SysMLMergeSession session = preparation.session().orElseThrow();
    // Then as above: changes, pendingConflicts, mergeNonConflictingChanges, resolve.
}
```

- The text is imported in the context of the snapshot, where it replaces the edited document: an unchanged reference
  keeps its target even if the current model renamed it since. The snapshot may leave out the standard libraries,
  which are then taken from the current resource set.
- Changes between the two parsed texts are applied to a copy of the snapshot before the final comparison. This
  keeps model details that the serializer omits from the text.
- The snapshot shares the identifiers of the current model, which relates the elements of both exactly, whatever
  changed in the current model. When nothing changed, the snapshot can be the current resource set itself; a current
  model left unchanged since the snapshot simply has no changes to report.
- The merged references to the snapshot's other documents and libraries are led to their current versions. A new
  reference of the text to an element deleted since from another document is a conflict whose
  `SysMLConflict.resolutions()` only allow `KEEP_CURRENT`.
- So is the deletion by the text of an element that another document of the current model uses: the merge only changes
  the edited document, and would leave the other one referring to an element outside the model.
- The text cannot refer to elements added to the current model after the snapshot: they are unresolved, which blocks
  the merge.
- The session modifies the current model in place, step by step. A client that must leave the editing context
  unchanged when a step fails, or undo a save at once, runs the steps within its editing domain.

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
  when it is the only one of its metaclass at that place. Identical siblings, such as the implicit parameters of a
  transition, are matched in order;
- a renamed element is matched with its origin when it kept its content apart from its name, or, if it was also
  edited, when it still holds some of the original content or is referred to in its place. The name is not needed:
  among look-alike additions at the same place, the renamed element is the one the unchanged elements refer to. Both
  versions can rename the same element, which is then a conflict;
- elements referred to are told apart by their match rather than their name, so that the content of an element is the
  same in a version that renamed an element it refers to;
- two versions agreeing on an element are related first, and the third version's element completes them, such as a
  value changed on one side only;
- two additions made on both sides at the same place are never paired, nor is a deleted element paired with an
  unrelated addition that took its place. In a version sharing the identifiers of the origin, such as the model a
  snapshot was taken from, a named element is only paired with the element of the origin bearing its identifier,
  however alike they are.

The session then treats as one change the parts of a value or multiplicity, and the parts of a deletion made by either
version. Changes made on both sides to the same value or multiplicity conflict, and a deletion is merged, kept pending,
discarded or undone as a whole.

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
- Textual saves are blocked when several look-alike elements at the same place could be renames of each other without
  evidence that distinguishes them. Rename one declaration at a time to keep their identities.
- Notes (`//`) are not part of the model: a draft adding or changing notes changes nothing, and a text exported from
  the model after the merge does not show them.

## Tests

The tests import `.sysml` fixtures into the SysON runtime metamodel with `SysMLParsingService`, against the standard
libraries, and serialize the results with `SysONTextSerializer`. Every fixture is valid SysML v2. Every merged model
must also be imported again without diagnostics, every element kept by the merge must keep its identity, and no
reference may lead to another version.

- `twoway/cases`: two versions of documents covering requirements, ports and interfaces, actions, states, values with
  units, enumerations and multiplicities, specializations, packages and imports, reordering and comments, flows,
  constraints and calculations, use cases.
- `threeway/scenarios`, `threeway/project`: concurrent editing sessions that merge without decision, including a
  larger vehicle model and a project of two documents, renames next to additions or combined with edits, an element
  replaced by another, crossed renames, reordered members, interfaces, states, dependencies, flags and short names,
  metadata, a moved package, identical comments, use cases and a larger refactoring.
- `threeway/conflicts`: one conflict per case, with the expected model for each decision: same value, multiplicity,
  retyping, deletion against edition, move or new reference on either side, same-name additions, concurrent moves,
  concurrent renames, rename against deletion, visibility, move into a deleted package, specialization, value against
  deletion.
- `threeway/blocked` and `SysMLMergeSessionContractTest`: what each step of a session reports, merges, blocks,
  discards and overrides, and what it rejects. `compare/SysMLStructuralMatchingTest` checks the matching rules on
  hand-built documents, and `SysMLDiffDescriberTest` how changes are described to the user.
- `threeway/wording`: merged draft changes exported as Alice wrote them (new elements, retyping, verbose keywords,
  library references, references to several elements, conflict decisions), and her spellings giving way once Bob
  renamed their target or removed their import. These
  cases compare the exported text line for line; the others compare models.
- `threeway/formatting`: a draft only written differently (indentation, blank lines, line breaks, spaces, CRLF line
  endings, notes, empty bodies, equivalent keywords, qualified or quoted names) changes nothing, with or without
  concurrent changes; a reformatted draft with a few edits only merges the edits. The CRLF fixtures are kept as
  written by a local `.gitattributes`.
- `threeway/snapshot` (`SysMLTextualDraftMergerTest`): the textual editor's case, with a snapshot of a project of two
  documents, the editing context holding the standard libraries, and a model that another user changed through the
  model API or not at all: renames of referenced elements on either side, references to elements deleted from the
  other document, texts that cannot be imported, successive saves from new snapshots.
- `threeway/stories` (`SysMLSuccessiveSessionsTest`): a document saved several times by Alice while Bob edits the
  model through the model API (`SysMLModelEdits`), with an editor refreshed after each save or keeping Alice's text,
  a change made again after a decision kept the current model, an addition undone, renames on alternate sides.
  Elements keep their identity across all the saves.
- `SysMLRandomEditsTest`: for 25 seeds, random renames, deletions, additions and documentation made by Alice and Bob on
  separate parts of the vehicle model merge without decision into the model obtained by making both sets of edits.
- `SysMLLargeModelTest`: edits on both sides of a generated document of about 3000 lines and 10000 elements made of
  look-alike definitions.
- `threeway/origin|alice|bob|expected`: the step-by-step use of the session API.

Importing a text takes about a second, mostly spent by the parser, while comparing three versions of a document of
6000 lines and 21000 elements takes about a second and merging takes milliseconds. `SysMLTextualDocuments` therefore
imports each fixture text once and hands out copies.
