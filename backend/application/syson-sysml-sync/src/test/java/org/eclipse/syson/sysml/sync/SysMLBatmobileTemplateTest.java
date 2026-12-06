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
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.sirius.components.emf.services.JSONResourceFactory;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.emfjson.resource.JsonResource;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expose;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/**
 * Saves texts of the Batmobile template, as a user does in the textual editor of a new Batmobile project.
 * <p>
 * The template was not imported from this text: its elements hold data the text does not show, or shows the same way
 * as different data, such as the visibility of its exposes, the order of the relationships of its redefinitions or the
 * alias identifiers of its successions. Deleting their lines must still delete them from the model.
 * </p>
 *
 * @author cbrun
 */
public class SysMLBatmobileTemplateTest {

    /** The Batmobile template, loaded once: each test edits its own copy. */
    private static Resource template;

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    private final SysMLParsingService parsingService = new SysMLParsingService();

    private ResourceSet project;

    private Resource batmobile;

    @BeforeEach
    public void createABatmobileProject() {
        this.project = new ResourceSetImpl();
        this.documents.lendLibraries(this.project);
        if (template == null) {
            template = loadTemplate(this.project);
            this.project.getResources().remove(template);
        }
        this.batmobile = new XMIResourceImpl(URI.createURI("sysml:///batmobile"));
        this.batmobile.getContents().addAll(EcoreUtil.copyAll(template.getContents()));
        this.project.getResources().add(this.batmobile);
    }

    /**
     * Loads the Batmobile template as SysON creates a Batmobile project, resolving its references to the libraries.
     */
    private static Resource loadTemplate(ResourceSet project) {
        project.getPackageRegistry().put(SysmlPackage.eNS_URI, SysmlPackage.eINSTANCE);
        Resource resource = new JSONResourceFactory().createResource(URI.createURI("sysml:///batmobile-template"),
                Map.of(JsonResource.OPTION_FORCE_DEFAULT_REFERENCE_SERIALIZATION, Boolean.TRUE));
        project.getResources().add(resource);
        try (InputStream input = new ClassPathResource("templates/Batmobile.json").getInputStream()) {
            resource.load(input, null);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        resolveStoredReferences(resource);
        return resource;
    }

    /**
     * Resolves the references a document stores to the libraries, as reading the model does. Unlike
     * {@link EcoreUtil#resolveAll(Resource)}, the derived references, such as inherited members, are not computed.
     */
    private static void resolveStoredReferences(Resource resource) {
        resource.getAllContents().forEachRemaining(object -> {
            for (EReference reference : object.eClass().getEAllReferences()) {
                if (!reference.isDerived() && !reference.isTransient() && !reference.isContainment() && !reference.isContainer()) {
                    Object value = object.eGet(reference, true);
                    if (value instanceof List<?> targets) {
                        targets.forEach(Objects::requireNonNull);
                    }
                }
            }
        });
    }

    @AfterEach
    public void closeTheProject() {
        this.documents.returnLibraries();
    }

    @DisplayName("GIVEN the Batmobile template, WHEN Alice deletes the exposes of view1 from the text, THEN they are deleted and the other exposes are kept")
    @Test
    public void deletesTheExposesOfAView() {
        String shown = this.documents.serialize(this.batmobile);
        List<String> others = this.exposesOutside("view1");
        assertThat(this.exposesOf("view1")).isNotEmpty();
        assertThat(others).isNotEmpty();

        String edited = withoutExposesOf(shown, "view1");
        String saved = this.save(shown, edited);

        // The view left without exposes has an empty body, which SysON does not write.
        String emptied = "ref view view1 : StandardViewDefinitions::GeneralView";
        assertThat(edited).contains(emptied + " {\n\t}");
        assertThat(saved).isEqualTo(edited.replace(emptied + " {\n\t}", emptied + ";"));
        assertThat(this.exposesOf("view1")).isEmpty();
        assertThat(this.exposesOutside("view1")).isEqualTo(others);
    }

    @DisplayName("GIVEN the Batmobile template, WHEN Alice deletes a line of an element the text writes like a parsed one, THEN it is deleted")
    @ParameterizedTest
    @ValueSource(strings = { "attribute :>> length :>", ":>> problemStatement :=", "then action startBatmobile;", "assert satisfy batmobileSpecification" })
    public void deletesALine(String line) {
        String shown = this.documents.serialize(this.batmobile);
        List<String> kept = new ArrayList<>(List.of(shown.split("\n", -1)));
        assertThat(kept.removeIf(text -> text.strip().startsWith(line))).isTrue();
        String edited = String.join("\n", kept);

        String saved = this.save(shown, edited);

        assertThat(saved).isEqualTo(edited);
    }

    /**
     * Removes the expose lines of a view from a text.
     */
    private static String withoutExposesOf(String text, String view) {
        List<String> kept = new ArrayList<>();
        boolean inView = false;
        for (String line : text.split("\n", -1)) {
            if (line.contains("view " + view + " ")) {
                inView = true;
            } else if (inView && line.strip().equals("}")) {
                inView = false;
            }
            if (!inView || !line.strip().startsWith("expose ")) {
                kept.add(line);
            }
        }
        return String.join("\n", kept);
    }

    private List<String> exposesOf(String view) {
        return this.exposes().stream().filter(expose -> view.equals(viewOf(expose))).map(SysMLBatmobileTemplateTest::describe).toList();
    }

    private List<String> exposesOutside(String view) {
        return this.exposes().stream().filter(expose -> !view.equals(viewOf(expose))).map(SysMLBatmobileTemplateTest::describe).toList();
    }

    private static String viewOf(Expose expose) {
        return ((Element) expose.eContainer()).getDeclaredName();
    }

    private static String describe(Expose expose) {
        return viewOf(expose) + " exposes " + expose.getImportedElement().getQualifiedName();
    }

    private List<Expose> exposes() {
        List<Expose> exposes = new ArrayList<>();
        this.batmobile.getAllContents().forEachRemaining(object -> {
            if (object instanceof Expose expose) {
                exposes.add(expose);
            }
        });
        return exposes;
    }

    /**
     * Saves an edited text of the shown Batmobile document, checking that nothing blocks the save, and gives the text of
     * the saved document.
     */
    private String save(String shown, String edited) {
        ResourceSet snapshot = SysMLTextualDocuments.snapshot(this.project);
        SysMLMergePreparation preparation = new SysMLTextualDraftMerger(this::parse).prepare(snapshot, this.project, this.batmobile.getURI(), shown, edited);
        assertThat(preparation.blockingDiagnostics()).isEmpty();
        SysMLMergeSession session = preparation.session().orElseThrow();
        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        return this.documents.serialize(this.batmobile);
    }

    private SysMLParsedDraft parse(ResourceSet context, String text) {
        SysMLParsingResult result = this.parsingService.parseAndLink(context, null, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        List<String> blocking = result.messages().stream()
                .filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .map(Message::body).toList();
        return new SysMLParsedDraft(result.root(), blocking);
    }
}
