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
import java.util.function.Consumer;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expose;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.SuccessionAsUsage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Saves texts of a model holding data the text does not show, as the textual editor does with the text it showed.
 * <p>
 * The exposes of a view are written {@code expose A;} whatever their visibility, and whether they import all members:
 * the exposes SysON's templates and diagram tools create differ there from the exposes read from the text. The elements
 * of SysON's templates also differ from the elements read from their text in the order of their relationships, or in
 * values such as alias identifiers.
 * </p>
 *
 * @author cbrun
 */
public class SysMLHiddenModelDataTest {

    private static final String VIEWS = """
            package Views {
                part def A;
                part def B {
                    part c;
                }
                view v1 {
                    expose A;
                    expose B;
                    expose B::c;
                }
                view v2 {
                    expose B::**;
                }
            }
            """;

    private static final String SHAPES = """
            package Shapes {
                part def Box {
                    attribute length;
                    attribute width;
                }
                part def Crate :> Box {
                    attribute :>> length;
                    attribute :>> width;
                }
                part crate : Crate {
                    attribute :>> length = 80;
                    attribute :>> width = 26;
                }
            }
            """;

    private static final String ACTIONS = """
            package Actions {
                action def Drive {
                    first start;
                    then action ignite;
                    then action steer;
                    then done;
                }
            }
            """;

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    private final SysMLParsingService parsingService = new SysMLParsingService();

    private ISysMLDraftParser parser = this::parse;

    private Resource document;

    private ResourceSet current;

    @BeforeEach
    public void openTheProject() {
        this.open("Views.sysml", VIEWS);
    }

    private void open(String documentName, String text) {
        this.document = this.documents.load(documentName, text);
        this.current = this.document.getResourceSet();
        this.documents.lendLibraries(this.current);
    }

    @AfterEach
    public void closeTheProject() {
        this.documents.returnLibraries();
    }

    @DisplayName("GIVEN exposes created by a template, with the default visibility, WHEN Alice deletes them from the text, THEN they are deleted")
    @Test
    public void deletesExposesWithTheDefaultVisibility() {
        this.changeExposes(expose -> expose.eUnset(expose.eClass().getEStructuralFeature("visibility")));
        assertThat(this.exposes()).allSatisfy(expose -> assertThat(expose.getVisibility()).isNotEqualTo(VisibilityKind.PROTECTED));

        String saved = this.save(this.shown().replaceAll("\\n\\s*expose [AB][^;]*;", ""));

        assertThat(saved).doesNotContain("expose");
        assertThat(this.exposes()).isEmpty();
    }

    @DisplayName("GIVEN exposes created by a diagram tool, which import all members, WHEN Alice deletes some from the text, THEN only these are deleted")
    @Test
    public void deletesExposesImportingAllMembers() {
        this.changeExposes(expose -> expose.setIsImportAll(true));

        String saved = this.save(this.shown().replace("expose A;", "").replace("expose B::**;", ""));

        assertThat(saved).doesNotContain("expose A;").doesNotContain("expose B::**;").contains("expose B;").contains("expose B::c;");
        assertThat(this.exposes()).hasSize(2).allSatisfy(expose -> assertThat(expose.isIsImportAll()).isTrue());
    }

    @DisplayName("GIVEN a hidden data of the model, WHEN Alice changes the text around it, THEN the hidden data is kept")
    @Test
    public void keepsHiddenDataOfTheElementsLeftInTheText() {
        this.changeExposes(expose -> expose.setIsImportAll(true));

        this.save(this.shown().replace("part c;", "part c;\n\t\tpart d;"));

        assertThat(this.exposes()).hasSize(4).allSatisfy(expose -> assertThat(expose.isIsImportAll()).isTrue());
    }

    @DisplayName("GIVEN a part of the text that the merge relates to no element of the model, WHEN Alice deletes it, THEN the save is refused instead of deleting nothing")
    @Test
    public void refusesDeletionsThatWouldDeleteNothing() {
        String shown = this.shown();
        // The text read back holds a part that the model does not: the merge cannot relate it to the model.
        this.parser = (context, text) -> this.parse(context, withGhost(shown, text));

        SysMLMergePreparation preparation = this.prepare(shown, shown.replace("part c;", "part c;\n\t\tpart d;"));

        assertThat(preparation.isBlocked()).isTrue();
        assertThat(preparation.blockingDiagnostics()).singleElement().asString().startsWith("Some changes of the text cannot be applied to the model:")
                .contains("Ghost");
        assertThat(this.documents.serialize(this.document)).isEqualTo(shown);
    }

    @DisplayName("GIVEN redefinitions holding their value before their redefinition, WHEN Alice deletes one from the text, THEN it is deleted")
    @Test
    public void deletesRedefinitionsHoldingTheirRelationshipsInAnotherOrder() {
        this.open("Shapes.sysml", SHAPES);
        String shown = this.shown();
        Element crate = SysMLTextualDocuments.find(this.document, "Shapes::crate").orElseThrow();
        for (Feature redefining : ((Type) crate).getOwnedFeature()) {
            FeatureValue value = redefining.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance).map(FeatureValue.class::cast)
                    .findFirst().orElseThrow();
            redefining.getOwnedRelationship().move(0, value);
        }
        assertThat(this.shown()).isEqualTo(shown);

        String edited = shown.replaceAll("\\n\\s*attribute :>> length = 80;", "");
        String saved = this.save(edited);

        assertThat(saved).isEqualTo(edited).doesNotContain("= 80");
    }

    @DisplayName("GIVEN successions holding an alias identifier, WHEN Alice deletes an action and its succession from the text, THEN they are deleted")
    @Test
    public void deletesSuccessionsToldApartByTheirPlace() {
        this.open("Actions.sysml", ACTIONS);
        String shown = this.shown();
        this.document.getAllContents().forEachRemaining(object -> {
            if (object instanceof SuccessionAsUsage succession) {
                succession.getAliasIds().add("template-" + succession.hashCode());
            }
        });
        assertThat(this.shown()).isEqualTo(shown);

        String edited = shown.replaceAll("\\n\\s*then action ignite;", "");
        String saved = this.save(edited);

        assertThat(saved).isEqualTo(edited).doesNotContain("ignite");
    }

    /**
     * Adds a part to the shown text, which the model does not hold.
     */
    private static String withGhost(String shown, String text) {
        String result = text;
        if (text.equals(shown)) {
            result = text.replace("part def A;", "part def A;\n\tpart def Ghost;");
        }
        return result;
    }

    private SysMLParsedDraft parse(ResourceSet context, String text) {
        SysMLParsingResult result = this.parsingService.parseAndLink(context, null, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        List<String> blocking = result.messages().stream()
                .filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .map(Message::body).toList();
        return new SysMLParsedDraft(result.root(), blocking);
    }

    private void changeExposes(Consumer<Expose> change) {
        this.exposes().forEach(change);
    }

    private List<Expose> exposes() {
        List<Expose> exposes = new java.util.ArrayList<>();
        this.document.getAllContents().forEachRemaining(object -> {
            if (object instanceof Expose expose) {
                exposes.add(expose);
            }
        });
        return exposes;
    }

    private String shown() {
        return this.documents.serialize(this.document);
    }

    /**
     * Prepares the save of an edited text from the text shown, against a snapshot of the current model.
     */
    private SysMLMergePreparation prepare(String shown, String edited) {
        ResourceSet snapshot = SysMLTextualDocuments.snapshot(this.current);
        return new SysMLTextualDraftMerger((context, text) -> this.parser.parse(context, text)).prepare(snapshot, this.current, this.document.getURI(), shown,
                edited);
    }

    /**
     * Saves an edited text of the shown document, checking that nothing blocks the save, and gives the text of the
     * saved document.
     */
    private String save(String edited) {
        SysMLMergePreparation preparation = this.prepare(this.shown(), edited);
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        SysMLMergeSession session = preparation.session().orElseThrow();
        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        return this.documents.serialize(this.document);
    }
}
