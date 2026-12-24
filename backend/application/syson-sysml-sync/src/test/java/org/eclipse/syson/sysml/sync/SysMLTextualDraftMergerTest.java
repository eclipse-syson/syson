/*******************************************************************************
 * Copyright (c) 2026 Obeo.
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Obeo - initial API and implementation
 *******************************************************************************/
package org.eclipse.syson.sysml.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.sysml.Dependency;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Merges a new text of a document into the current model as the SysON textual editor does: the origin is a snapshot of
 * the project taken when the editor showed the document, the draft is Alice's new text, and the current model is the
 * editing context's resource set, which Bob may have changed through the model API, or not at all.
 * <p>
 * The project holds two documents: Alice edits {@code Architecture.sysml}, which refers to {@code Definitions.sysml}.
 * The current resource set holds the standard libraries, as an editing context does; the snapshot does not.
 * </p>
 *
 * @author cbrun
 */
public class SysMLTextualDraftMergerTest {

    private static final String FOLDER = "threeway/snapshot/";

    private static final String DEFINITIONS = "Definitions.sysml";

    private static final String ARCHITECTURE = "Architecture.sysml";

    private static final String ALICE = "alice";

    private static final String CAR = "Architecture::car";

    private static final String WHEELS = "Architecture::car::wheels";

    private static final String ENGINE = "Architecture::car::engine";

    private static final String ENGINE_DEFINITION = "Definitions::Engine";

    private static final String BATTERY_DEFINITION = "Definitions::Battery";

    private static final URI DOCUMENT = URI.createURI("memory:/" + ARCHITECTURE);

    private static final URI USED_DOCUMENT = URI.createURI("memory:/" + DEFINITIONS);

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    private final SysMLParsingService parsingService = new SysMLParsingService();

    /** The adapter of SysON's parsing service documented on {@link ISysMLDraftParser}. */
    private final ISysMLDraftParser parser = (context, text) -> {
        SysMLParsingResult result = this.parsingService.parseAndLink(context, null, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        List<String> blocking = result.messages().stream()
                .filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .map(Message::body).toList();
        return new SysMLParsedDraft(result.root(), blocking);
    };

    private final SysMLTextualDraftMerger merger = new SysMLTextualDraftMerger(this.parser);

    private List<Resource> live;

    private ResourceSet current;

    private ResourceSet snapshot;

    @BeforeEach
    public void openTheEditor() {
        this.live = this.documents.loadProject("threeway/snapshot", DEFINITIONS, ARCHITECTURE);
        this.current = this.live.get(0).getResourceSet();
        this.snapshot = SysMLTextualDocuments.snapshot(this.current);
        this.documents.lendLibraries(this.current);
    }

    @AfterEach
    public void closeTheEditor() {
        this.documents.returnLibraries();
    }

    @Test
    public void blocksAmbiguousRenamesOfIdenticalSiblings() {
        String base = "package Shop { part def Helmet; part def Lock; }";
        var shop = new ResourceImpl(URI.createURI("memory:/Shop.sysml"));
        this.current.getResources().add(shop);
        shop.getContents().add(this.parser.parse(this.current, base).root());
        var helmet = SysMLTextualDocuments.find(shop, "Shop::Helmet").orElseThrow();
        var lock = SysMLTextualDocuments.find(shop, "Shop::Lock").orElseThrow();
        String helmetId = helmet.getElementId();
        String lockId = lock.getElementId();

        var original = SysMLTextualDocuments.snapshot(this.current);
        var ambiguous = this.merger.prepare(original, this.current, shop.getURI(), base,
                "package Shop { part def Hat; part def Padlock; }");
        assertThat(ambiguous.isBlocked()).isTrue();
        assertThat(ambiguous.blockingDiagnostics()).anySatisfy(message -> assertThat(message).contains("Ambiguous rename", "Helmet", "Hat", "Padlock"));
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Helmet")).containsSame(helmet);
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Lock")).containsSame(lock);
        assertThat(helmet.getElementId()).isEqualTo(helmetId);
        assertThat(lock.getElementId()).isEqualTo(lockId);

        var unique = this.merger.prepare(original, this.current, shop.getURI(), base,
                "package Shop { part def Hat; part def Lock; }");
        assertThat(unique.session().orElseThrow().mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Hat")).containsSame(helmet);
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Lock")).containsSame(lock);
    }

    @Test
    public void permitsDeletingAndAddingUnrelatedDeclarations() {
        String base = "package Shop { part def Helmet; part def Lock; }";
        var shop = new ResourceImpl(URI.createURI("memory:/Shop.sysml"));
        this.current.getResources().add(shop);
        shop.getContents().add(this.parser.parse(this.current, base).root());
        var lock = SysMLTextualDocuments.find(shop, "Shop::Lock").orElseThrow();

        var original = SysMLTextualDocuments.snapshot(this.current);
        var preparation = this.merger.prepare(original, this.current, shop.getURI(), base,
                "package Shop { item def Saddle; part def Lock; }");
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        assertThat(preparation.session().orElseThrow().mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Helmet")).isEmpty();
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Saddle")).isPresent();
        assertThat(SysMLTextualDocuments.find(shop, "Shop::Lock")).containsSame(lock);
    }

    @DisplayName("GIVEN a document shown in the editor, WHEN Alice only adds or removes ref on a usage that stays non-composite and saves, THEN the document is exported as she wrote it")
    @ParameterizedTest(name = "{1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "package Shop { part a; }|part a;|ref part a;",
        "package Shop { ref part a; }|ref part a;|part a;",
    })
    public void keepsRefOnlyEdits(String base, String written, String rewritten) {
        var shop = new ResourceImpl(URI.createURI("memory:/Shop.sysml"));
        this.current.getResources().add(shop);
        shop.getContents().add(this.parser.parse(this.current, base).root());
        var original = SysMLTextualDocuments.snapshot(this.current);
        String shown = this.documents.serialize(shop);
        String edited = shown.replace(written, rewritten);
        assertThat(edited).isNotEqualTo(shown);

        var preparation = this.merger.prepare(original, this.current, shop.getURI(), shown, edited);
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        var report = preparation.session().orElseThrow().mergeNonConflictingChanges();

        assertThat(report.isComplete()).isTrue();
        assertThat(report.merged()).isEmpty();
        assertThat(this.documents.serialize(shop)).isEqualTo(edited);
    }

    @DisplayName("GIVEN a model Bob did not change, WHEN Alice saves a new text, THEN her changes are merged, renamed elements keep their identity and references lead to the current model")
    @Test
    public void mergesTheTextIntoAnUnchangedModel() {
        Element car = this.architecture(CAR);
        Element wheels = this.architecture(WHEELS);

        SysMLMergeSession session = this.prepare(this.snapshot, ALICE);

        assertThat(session.changes()).isNotEmpty().allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        this.assertArchitecture("merged-without-bob");
        assertThat(this.architecture(CAR)).isSameAs(car);
        assertThat(this.architecture("Architecture::car::tyres")).as("renamed in the text").isSameAs(wheels);
        assertThat(this.typeOf("Architecture::car::battery")).isSameAs(SysMLTextualDocuments.find(this.live.get(0), BATTERY_DEFINITION).orElseThrow());
        assertThat(this.documents.serialize(this.live.get(1))).as("exported as Alice's text imported alone")
                .isEqualTo(this.documents.serialize(this.importWith(DEFINITIONS, ALICE)));
    }

    @DisplayName("GIVEN no snapshot because the model did not change, WHEN Alice saves a new text with the current resource set as origin, THEN her changes are merged")
    @Test
    public void mergesWithTheCurrentResourceSetAsOrigin() {
        SysMLMergeSession session = this.prepare(this.current, ALICE);

        assertThat(session.changes()).allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        this.assertArchitecture("merged-without-bob");
    }

    @DisplayName("GIVEN Bob renamed an element Alice's text refers to, WHEN she saves, THEN the unchanged reference keeps its target and both sides' changes are merged")
    @Test
    public void keepsReferencesToElementsRenamedMeanwhile() {
        String shown = this.documents.serialize(this.live.get(1));
        Element engineDefinition = SysMLTextualDocuments.find(this.live.get(0), ENGINE_DEFINITION).orElseThrow();
        Element engine = this.architecture(ENGINE);
        String engineId = engine.getElementId();
        new SysMLModelEdits(this.live.get(0)).rename(ENGINE_DEFINITION, "Motor");
        new SysMLModelEdits(this.live.get(1)).rename(ENGINE, "motor");
        this.typedPart(CAR, "seat", "Definitions::Seat");

        var preparation = this.merger.prepare(this.snapshot, this.current, DOCUMENT, shown, this.text(ALICE));
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        var session = preparation.session().orElseThrow();

        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.documents.serializeModelOnly(this.live.get(1)))
                .isEqualTo(this.documents.serializeModelOnly(this.importWith("DefinitionsRenamed.sysml", "merged-with-bob")));
        assertThat(this.architecture("Architecture::car::motor")).isSameAs(engine);
        assertThat(engine.getElementId()).isEqualTo(engineId);
        assertThat(this.typeOf("Architecture::car::motor")).isSameAs(engineDefinition);
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    @Test
    @DisplayName("Valid drafts reuse both parsed texts and check for conflicts with the latest model")
    public void reusesParsedTextsAndChecksCurrentConflicts() {
        String shown = this.documents.serialize(this.live.get(1));
        var baseline = new SysMLTextualDraftMerger.Baseline(shown);
        String edited = this.text(ALICE).replace("part tyres", "part tires");
        var originalParses = new AtomicInteger();
        var draftParses = new AtomicInteger();
        var cachingMerger = new SysMLTextualDraftMerger((context, text) -> {
            if (shown.equals(text)) {
                originalParses.incrementAndGet();
            } else if (edited.equals(text)) {
                draftParses.incrementAndGet();
            }
            return this.parser.parse(context, text);
        });

        var invalid = cachingMerger.prepareWithBaseline(this.snapshot, this.current, DOCUMENT, baseline, this.text("syntax-error"));
        assertThat(invalid.isBlocked()).isTrue();
        assertThat(originalParses.get()).isZero();

        var initial = cachingMerger.prepareWithBaseline(this.snapshot, this.current, DOCUMENT, baseline, edited);
        assertThat(initial.session().orElseThrow().pendingConflicts()).isEmpty();
        assertThat(originalParses.get()).isOne();
        assertThat(draftParses.get()).isOne();

        new SysMLModelEdits(this.live.get(1)).rename(WHEELS, "rims");
        var concurrent = cachingMerger.prepareWithBaseline(this.snapshot, this.current, DOCUMENT, baseline, edited);
        assertThat(concurrent.session().orElseThrow().pendingConflicts()).hasSize(1);
        assertThat(originalParses.get()).isOne();
        assertThat(draftParses.get()).isOne();
        assertThat(this.architecture("Architecture::car::rims").getDeclaredName()).isEqualTo("rims");
    }

    @Test
    public void redirectsDependencyEndsToCurrentDefinitionsAfterRename() {
        String shown = this.documents.serialize(this.live.get(1));
        Resource definitions = this.live.get(0);
        new SysMLModelEdits(definitions).rename(ENGINE_DEFINITION, "Motor");

        SysMLMergeSession session = this.prepareSave(DOCUMENT, shown, "dependency");

        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        Dependency dependency = (Dependency) this.architecture("Architecture::powers");
        assertThat(dependency.getClient()).containsExactly(SysMLTextualDocuments.find(definitions, BATTERY_DEFINITION).orElseThrow());
        assertThat(dependency.getSupplier()).containsExactly(SysMLTextualDocuments.find(definitions, "Definitions::Motor").orElseThrow(),
                SysMLTextualDocuments.find(definitions, "Definitions::Wheel").orElseThrow());
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    @Test
    public void restrictsAConcurrentRetypingWhenTheDraftTypeWasDeleted() {
        String shown = this.documents.serialize(this.live.get(1));
        var definitions = new SysMLModelEdits(this.live.get(0));
        definitions.delete(BATTERY_DEFINITION);
        Type seat = (Type) definitions.element("Definitions::Seat");
        Feature engine = (Feature) this.architecture(ENGINE);
        engine.getOwnedTyping().getFirst().setType(seat);

        SysMLMergeSession session = this.prepareSave(DOCUMENT, shown, "retyped");

        this.keepOnlyCurrent(session, BATTERY_DEFINITION);
        assertThat(this.typeOf(ENGINE)).isSameAs(seat);
    }

    @Test
    public void restrictsDeletionOfARenamedDefinitionUsedByAnotherDocument() {
        String shown = this.documents.serialize(this.live.get(0));
        new SysMLModelEdits(this.live.get(0)).rename("Definitions::Wheel", "Rim");

        SysMLMergeSession session = this.prepareSave(USED_DOCUMENT, shown, "without-wheel");

        this.keepOnlyCurrent(session, "Definitions::Rim");
        assertThat(this.typeOf(WHEELS)).isSameAs(SysMLTextualDocuments.find(this.live.get(0), "Definitions::Rim").orElseThrow());
    }

    private void keepOnlyCurrent(SysMLMergeSession session, String target) {
        List<SysMLConflict> conflicts = session.mergeNonConflictingChanges().pendingConflicts();
        assertThat(conflicts).hasSize(1);
        SysMLConflict conflict = conflicts.getFirst();
        assertThat(conflict.currentChanges()).isNotEmpty();
        assertThat(conflict.description()).contains(target);
        assertThat(conflict.resolutions()).containsExactly(ConflictResolution.KEEP_CURRENT);
        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflict.id(), ConflictResolution.KEEP_CURRENT))).isComplete()).isTrue();
    }

    @Test
    public void keepsAnEditOnTheOriginalWhenACopyRetainsItsIdentifiers() {
        Element wheels = this.architecture(WHEELS);
        Relationship copy = EcoreUtil.copy(wheels.getOwningRelationship());
        Element spare = copy.getOwnedRelatedElement().getFirst();
        spare.setDeclaredName("spares");
        this.architecture(CAR).getOwnedRelationship().add(copy);

        SysMLMergeSession session = this.prepare(this.snapshot, "edited");

        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.architecture(WHEELS)).isSameAs(wheels);
        assertThat(this.architecture("Architecture::car::spares")).isSameAs(spare);
        assertThat(this.documents.serialize(this.live.get(1))).contains("wheels : Wheel [6]", "spares : Wheel [4]");
    }

    @Test
    public void redirectsAReferenceByFragmentWhenTheTargetHasNoIdentifier() {
        String shown = this.documents.serialize(this.live.get(1));
        Element battery = SysMLTextualDocuments.find(this.live.get(0), BATTERY_DEFINITION).orElseThrow();
        battery.setElementId(null);
        SysMLTextualDocuments.find(this.snapshot.getResource(USED_DOCUMENT, false), BATTERY_DEFINITION).orElseThrow().setElementId(null);

        SysMLMergeSession session = this.prepareSave(DOCUMENT, shown, ALICE);

        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.typeOf("Architecture::car::battery")).isSameAs(battery);
    }

    @Test
    public void refusesToRetargetAReferenceToADifferentKindWithTheSameIdentifier() {
        String shown = this.documents.serialize(this.live.get(1));
        var edits = new SysMLModelEdits(this.live.get(0));
        String identifier = edits.element(BATTERY_DEFINITION).getElementId();
        edits.delete(BATTERY_DEFINITION);
        edits.addPart("Definitions", "battery", null);
        edits.element("Definitions::battery").setElementId(identifier);

        SysMLMergeSession session = this.prepareSave(DOCUMENT, shown, ALICE);

        assertThat(session.mergeNonConflictingChanges().pendingConflicts()).singleElement().satisfies(conflict -> {
            assertThat(conflict.description()).contains(BATTERY_DEFINITION);
            assertThat(conflict.resolutions()).containsExactly(ConflictResolution.KEEP_CURRENT);
        });
    }

    @Test
    public void blocksEditsWhenTheDisplayedMultiplicityDisagreesWithTheSnapshot() {
        String before = this.documents.serialize(this.live.get(1));

        var preparation = this.merger.prepare(this.snapshot, this.current, DOCUMENT, this.text("shown"), this.text("edited"));

        assertThat(preparation.isBlocked()).isTrue();
        assertThat(preparation.blockingDiagnostics()).singleElement().asString().contains("Cannot apply the textual change", "wheels");
        assertThat(this.documents.serialize(this.live.get(1))).isEqualTo(before);
    }

    @Test
    public void blocksEditsWhenTheDisplayedTypeIsMissingFromTheSnapshot() {
        var preparation = this.merger.prepare(this.snapshot, this.current, DOCUMENT, this.text("merged-with-bob"), this.text(ALICE));

        assertThat(preparation.isBlocked()).isTrue();
        assertThat(preparation.blockingDiagnostics()).contains("The original document could not be reparsed safely.")
                .anySatisfy(message -> assertThat(message).contains("Motor"));
    }

    @Test
    public void protectsAReferenceAddedInAnotherDocumentAfterTheSnapshot() {
        String shown = this.documents.serialize(this.live.get(0));
        assertThat(this.prepareSave(DOCUMENT, this.documents.serialize(this.live.get(1)), "dependency").mergeNonConflictingChanges().isComplete()).isTrue();
        Dependency dependency = (Dependency) this.architecture("Architecture::powers");

        SysMLMergeSession session = this.prepareSave(USED_DOCUMENT, shown, "without-battery");

        SysMLConflict conflict = session.mergeNonConflictingChanges().pendingConflicts().getFirst();
        assertThat(conflict.description()).contains(BATTERY_DEFINITION);
        assertThat(conflict.resolutions()).containsExactly(ConflictResolution.KEEP_CURRENT);
        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflict.id(), ConflictResolution.KEEP_CURRENT))).isComplete()).isTrue();
        assertThat(dependency.getClient()).containsExactly(SysMLTextualDocuments.find(this.live.get(0), BATTERY_DEFINITION).orElseThrow());
    }

    @DisplayName("GIVEN Bob deleted an element of another document that Alice's new text refers to, WHEN she saves, THEN it is a conflict only keeping the current model settles")
    @Test
    public void reportsReferencesToElementsDeletedMeanwhile() {
        new SysMLModelEdits(this.live.get(0)).delete(BATTERY_DEFINITION);

        SysMLMergeSession session = this.prepare(this.snapshot, ALICE);
        SysMLConflict conflict = session.mergeNonConflictingChanges().pendingConflicts().get(0);

        assertThat(session.pendingConflicts()).hasSize(1);
        assertThat(conflict.description()).contains("deleted from the current model").contains(BATTERY_DEFINITION);
        assertThat(conflict.resolutions()).containsExactly(ConflictResolution.KEEP_CURRENT);
        assertThat(conflict.currentChanges()).isEmpty();
        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflict.id(), ConflictResolution.TAKE_DRAFT))).rejectedDecisions())
                .singleElement().asString().contains("refers to elements deleted from the current model");

        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflict.id(), ConflictResolution.KEEP_CURRENT))).isComplete()).isTrue();
        assertThat(this.documents.serialize(this.live.get(1))).contains("part tyres").contains("part battery;");
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    @Test
    @DisplayName("A draft reference to a deleted document conflicts with its removal")
    public void refusesReferencesIntoDeletedDocuments() {
        this.current.getResources().remove(this.live.get(0));
        var session = this.prepare(this.snapshot, ALICE);
        assertThat(session.pendingConflicts()).anySatisfy(conflict -> assertThat(conflict.description()).contains(BATTERY_DEFINITION));
    }

    @DisplayName("GIVEN an editor showing the model again after each save, WHEN Alice saves twice and Bob only changes the model before the first save, THEN both saves merge and elements keep their identity")
    @Test
    public void savesSeveralTimesFromNewSnapshots() {
        Element engine = this.architecture(ENGINE);
        new SysMLModelEdits(this.live.get(0)).rename("Definitions::Wheel", "Rim");

        assertThat(this.prepare(this.snapshot, ALICE).mergeNonConflictingChanges().isComplete()).isTrue();

        // The editor shows the merged document, from a new snapshot; Bob changes nothing more.
        ResourceSet secondSnapshot = SysMLTextualDocuments.snapshot(this.current);
        String shown = this.documents.serialize(this.live.get(1));
        assertThat(shown).contains("part tyres : Rim [4];");
        String edited = shown.replace("part engine : Engine;", "part engine : Engine;\n\t\tpart spareTyre : Rim;");
        SysMLMergePreparation second = this.merger.prepare(secondSnapshot, this.current, DOCUMENT, edited);

        SysMLMergeSession session = second.session().orElseThrow();
        assertThat(session.changes()).isNotEmpty().allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.typeOf("Architecture::car::spareTyre")).isSameAs(SysMLTextualDocuments.find(this.live.get(0), "Definitions::Rim").orElseThrow());
        assertThat(this.architecture(ENGINE)).isSameAs(engine);
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    @Test
    @DisplayName("Saving a textual addition preserves model data absent from the source text")
    public void preservesModelDataAbsentFromText() {
        Resource document = this.live.get(1);
        var root = (Element) document.getContents().getFirst();
        var annotation = EcoreFactory.eINSTANCE.createEAnnotation();
        annotation.setSource("model-only");
        root.getEAnnotations().add(annotation);
        var origin = SysMLTextualDocuments.snapshot(this.current);
        String shown = this.documents.serialize(document);
        String edited = shown.replace("part engine : Engine;", "part engine : Engine; part spareEngine : Engine;");

        var preparation = this.merger.prepare(origin, this.current, DOCUMENT, shown, edited);
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        var session = preparation.session().orElseThrow();
        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(root.getEAnnotations()).contains(annotation);
        assertThat(this.typeOf("Architecture::car::spareEngine")).isSameAs(SysMLTextualDocuments.find(this.live.get(0), ENGINE_DEFINITION).orElseThrow());
    }

    @DisplayName("GIVEN a text with a syntax error or an unresolved reference, WHEN Alice saves, THEN the merge is refused with the diagnostics and nothing changes")
    @Test
    public void refusesTextsThatCannotBeImported() {
        String exported = this.documents.serialize(this.live.get(1));

        SysMLMergePreparation syntaxError = this.merger.prepare(this.snapshot, this.current, DOCUMENT, this.text("syntax-error"));
        SysMLMergePreparation unresolved = this.merger.prepare(this.snapshot, this.current, DOCUMENT, this.text("unresolved"));

        assertThat(syntaxError.isBlocked()).isTrue();
        assertThat(syntaxError.blockingDiagnostics()).isNotEmpty();
        assertThat(unresolved.isBlocked()).isTrue();
        assertThat(unresolved.blockingDiagnostics()).anySatisfy(diagnostic -> assertThat(diagnostic).contains("Gearbox"));
        assertThat(this.documents.serialize(this.live.get(1))).isEqualTo(exported);
    }

    @DisplayName("GIVEN a document deleted from the current model or missing from the snapshot, WHEN Alice saves, THEN the merge is refused")
    @Test
    public void refusesDocumentsMissingFromAVersion() {
        URI other = URI.createURI("memory:/Other.sysml");

        assertThat(this.merger.prepare(this.snapshot, this.current, other, this.text(ALICE)).blockingDiagnostics()).hasSize(2);

        this.current.getResources().remove(this.live.get(1));
        SysMLMergePreparation deleted = this.merger.prepare(this.snapshot, this.current, DOCUMENT, this.text(ALICE));

        assertThat(deleted.isBlocked()).isTrue();
        assertThat(deleted.blockingDiagnostics()).singleElement().satisfies(diagnostic -> assertThat(diagnostic).contains("no longer exists"));
    }

    @DisplayName("GIVEN a document another document uses, WHEN Alice saves a new text of it, THEN the text is imported without the previous version of the document and merged")
    @Test
    public void mergesTheTextOfADocumentOtherDocumentsUse() {
        Element engine = SysMLTextualDocuments.find(this.live.get(0), ENGINE_DEFINITION).orElseThrow();
        String edited = this.documents.serialize(this.live.get(0)).replace("part def Battery;", "part def Saddle;");

        SysMLMergePreparation preparation = this.merger.prepare(this.snapshot, this.current, USED_DOCUMENT, edited);

        assertThat(preparation.blockingDiagnostics()).isEmpty();
        SysMLMergeSession session = preparation.session().orElseThrow();
        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(SysMLTextualDocuments.find(this.live.get(0), "Definitions::Saddle")).isPresent();
        assertThat(SysMLTextualDocuments.find(this.live.get(0), BATTERY_DEFINITION)).isEmpty();
        assertThat(SysMLTextualDocuments.find(this.live.get(0), ENGINE_DEFINITION)).containsSame(engine);
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    @DisplayName("GIVEN definitions another document uses, one of them only since Bob's change, WHEN Alice deletes them from the text, THEN each deletion is a conflict only keeping the current model settles")
    @Test
    public void reportsDeletionsOfElementsOtherDocumentsUse() {
        Element wheel = SysMLTextualDocuments.find(this.live.get(0), "Definitions::Wheel").orElseThrow();
        String edited = this.documents.serialize(this.live.get(0)).replace("part def Wheel;", "").replace("part def Seat;", "");
        this.typedPart(CAR, "seat", "Definitions::Seat");

        SysMLMergePreparation preparation = this.merger.prepare(this.snapshot, this.current, USED_DOCUMENT, edited);
        SysMLMergeSession session = preparation.session().orElseThrow();
        List<SysMLConflict> conflicts = session.mergeNonConflictingChanges().pendingConflicts();

        assertThat(conflicts).hasSize(2).allSatisfy(conflict -> {
            assertThat(conflict.description()).contains("deletes elements other documents use");
            assertThat(conflict.resolutions()).containsExactly(ConflictResolution.KEEP_CURRENT);
        });
        assertThat(conflicts).anySatisfy(conflict -> assertThat(conflict.description()).contains("Definitions::Wheel"))
                .anySatisfy(conflict -> assertThat(conflict.description()).contains("Definitions::Seat"));
        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflicts.get(0).id(), ConflictResolution.TAKE_DRAFT))).rejectedDecisions())
                .singleElement().asString().contains("deletes elements other documents use");
        var decisions = conflicts.stream().map(conflict -> new SysMLConflictDecision(conflict.id(), ConflictResolution.KEEP_CURRENT)).toList();
        assertThat(session.resolve(decisions).isComplete()).isTrue();
        assertThat(this.typeOf(WHEELS)).isSameAs(wheel);
        assertThat(this.typeOf("Architecture::car::seat").eResource()).isSameAs(this.live.get(0));
    }

    @DisplayName("GIVEN Bob replaced a part by a renamed duplicate, WHEN Alice saves a change of the original part, THEN her change conflicts with the deletion instead of landing on the duplicate")
    @Test
    public void keepsChangesOfDeletedElementsOffTheirLookAlikes() {
        String edited = this.documents.serialize(this.live.get(1)).replace("part engine : Engine;", "part engine : Engine [2];");
        Element engine = this.architecture(ENGINE);
        Relationship duplicate = EcoreUtil.copy(engine.getOwningRelationship());
        duplicate.setElementId(UUID.randomUUID().toString());
        duplicate.eAllContents().forEachRemaining(content -> ((Element) content).setElementId(UUID.randomUUID().toString()));
        ((Element) duplicate.getOwnedRelatedElement().get(0)).setDeclaredName("motor");
        new SysMLModelEdits(this.live.get(1)).delete(engine);
        this.architecture(CAR).getOwnedRelationship().add(duplicate);

        SysMLMergeSession session = this.merger.prepare(this.snapshot, this.current, DOCUMENT, edited).session().orElseThrow();

        assertThat(session.pendingConflicts()).isNotEmpty().allSatisfy(conflict -> assertThat(conflict.description()).contains("car::engine"));
        session.mergeNonConflictingChanges();
        assertThat(this.documents.serialize(this.live.get(1))).contains("part motor : Engine;").doesNotContain("[2]");
    }

    private SysMLMergeSession prepareSave(URI document, String shown, String draft) {
        SysMLMergePreparation preparation = this.merger.prepare(this.snapshot, this.current, document, shown, this.text(draft));
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        return preparation.session().orElseThrow();
    }

    private SysMLMergeSession prepare(ResourceSet origin, String text) {
        SysMLMergePreparation preparation = this.merger.prepare(origin, this.current, DOCUMENT, this.text(text));
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        return preparation.session().orElseThrow();
    }

    /**
     * Adds a part typed by a definition of another document, as Bob would in a diagram.
     */
    private void typedPart(String owner, String name, String type) {
        new SysMLModelEdits(this.live.get(1)).addPart(this.architecture(owner), name,
                (Type) SysMLTextualDocuments.find(this.live.get(0), type).orElseThrow());
    }

    private Element typeOf(String part) {
        return this.architecture(part).getOwnedRelationship().stream().filter(FeatureTyping.class::isInstance).map(FeatureTyping.class::cast).findFirst()
                .orElseThrow().getType();
    }

    private Element architecture(String qualifiedName) {
        return SysMLTextualDocuments.find(this.live.get(1), qualifiedName).orElseThrow();
    }

    private String text(String name) {
        return SysMLTextualDocuments.read(FOLDER + name + ".sysml");
    }

    /**
     * Checks that the merged document is the expected one, imported with the unchanged definitions, and refers to no
     * other version.
     */
    private void assertArchitecture(String expected) {
        assertThat(this.documents.serializeModelOnly(this.live.get(1))).isEqualTo(this.documents.serializeModelOnly(this.importWith(DEFINITIONS, expected)));
        assertThat(SysMLTextualDocuments.foreignReferences(this.live.get(1))).isEmpty();
    }

    /**
     * Imports an expected architecture with the given definitions. Importing takes the libraries back, so they are
     * lent again to the current resource set afterwards.
     */
    private Resource importWith(String definitions, String architecture) {
        ResourceSet project = new org.eclipse.emf.ecore.resource.impl.ResourceSetImpl();
        this.documents.load(project, DEFINITIONS, SysMLTextualDocuments.read(FOLDER + definitions));
        Resource expected = this.documents.load(project, ARCHITECTURE, this.text(architecture));
        this.documents.lendLibraries(this.current);
        return expected;
    }
}
