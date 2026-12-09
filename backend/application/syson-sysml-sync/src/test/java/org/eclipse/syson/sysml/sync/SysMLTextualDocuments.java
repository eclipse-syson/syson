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
import static org.assertj.core.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.application.configuration.SysONDefaultLibrariesConfiguration;
import org.eclipse.syson.application.configuration.SysONLoadDefaultLibrariesOnApplicationStartConfiguration;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.metamodel.services.textual.ImportedText;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;

/**
 * Turns textual SysML into documents of the SysON runtime metamodel and back, the way SysON imports and exports
 * {@code .sysml} files.
 * <p>
 * Each imported document lives in its own resource set. With the standard libraries, references to library elements
 * point to a single, shared and immutable copy of the libraries, as in a SysON editing context where every version of
 * a project sees the same libraries.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLTextualDocuments {

    private static List<Resource> standardLibraries;

    private static final ResourceSet LIBRARY_HOLDER = new ResourceSetImpl();

    /** The documents imported so far, by libraries, document name and text; they are only handed out as copies. */
    private static final Map<String, Resource> IMPORTED = new ConcurrentHashMap<>();

    private final SysMLParsingService parsingService = new SysMLParsingService();

    private final List<Resource> libraries;

    /**
     * Creates a loader resolving references only within the loaded documents, for fixtures that do not need the
     * standard libraries.
     */
    public SysMLTextualDocuments() {
        this.libraries = List.of();
    }

    private SysMLTextualDocuments(List<Resource> libraries) {
        this.libraries = libraries;
    }

    /**
     * Creates a loader that also resolves references to the SysML and KerML standard libraries, loaded once per test
     * run.
     *
     * @return the loader.
     */
    public static synchronized SysMLTextualDocuments withStandardLibraries() {
        if (standardLibraries == null) {
            standardLibraries = List.copyOf(new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration())
                    .getLibrariesResourceSet().getResources());
            LIBRARY_HOLDER.getResources().addAll(standardLibraries);
        }
        return new SysMLTextualDocuments(standardLibraries);
    }

    /**
     * Imports a SysML text as one document, failing the test on any import error or unresolved reference.
     *
     * @param documentName
     *            the document name; versions of the same file must use the same name.
     * @param text
     *            the SysML text.
     * @return the resource holding the imported root namespace.
     */
    public Resource load(String documentName, String text) {
        String key = this.libraries.isEmpty() + ":" + documentName + ":" + text;
        Resource imported = IMPORTED.computeIfAbsent(key, ignored -> this.load(new ResourceSetImpl(), documentName, text));
        return this.copy(imported);
    }

    /**
     * Copies an imported document into its own project, as another import of the same text would give it: new
     * identifiers, the same references to the libraries and the same recorded wording.
     * <p>
     * Importing a text takes about a second; tests import the same fixtures many times.
     * </p>
     */
    private Resource copy(Resource imported) {
        EcoreUtil.Copier copier = new EcoreUtil.Copier();
        List<EObject> roots = new ArrayList<>(copier.copyAll(imported.getContents()));
        copier.copyReferences();
        ImportedText importedText = new ImportedText();
        copier.forEach((original, copy) -> {
            importedText.copyKeywords(original, copy);
            for (EReference reference : original.eClass().getEAllReferences()) {
                if (!reference.isContainment()) {
                    importedText.copyReferenceSpelling(original, copy, reference);
                }
            }
            if (copy instanceof Element element) {
                element.setElementId(UUID.randomUUID().toString());
            }
        });
        Resource resource = new XMIResourceImpl(imported.getURI());
        resource.getContents().addAll(roots);
        new ResourceSetImpl().getResources().add(resource);
        return resource;
    }

    /**
     * Imports a SysML text as one document of a project, resolving its references against the documents already in
     * the project.
     * <p>
     * The libraries join the project only while the text is linked, then go back to their holder, so that every
     * project refers to the same library elements without owning them.
     * </p>
     *
     * @param project
     *            the resource set of one version of a project, receiving the new document.
     * @param documentName
     *            the document name; versions of the same file must use the same name.
     * @param text
     *            the SysML text.
     * @return the resource holding the imported root namespace.
     */
    public Resource load(ResourceSet project, String documentName, String text) {
        SysMLParsingResult result;
        project.getResources().addAll(this.libraries);
        try {
            result = this.parsingService.parseAndLink(project, null, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        } finally {
            LIBRARY_HOLDER.getResources().addAll(this.libraries);
        }
        assertThat(result.messages()).as("Import diagnostics of %s", documentName)
                .filteredOn(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .isEmpty();
        assertThat(result.root()).isNotNull();
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/" + documentName));
        resource.getContents().add(result.root());
        project.getResources().add(resource);
        return resource;
    }

    /**
     * Lends the standard libraries to a project, as a SysON editing context holds them, until
     * {@link #returnLibraries()}. Importing a text meanwhile takes them back.
     *
     * @param project
     *            the resource set of a project.
     */
    public void lendLibraries(ResourceSet project) {
        project.getResources().addAll(this.libraries);
    }

    /**
     * Gives the standard libraries back to their holder after {@link #lendLibraries(ResourceSet)}.
     */
    public void returnLibraries() {
        LIBRARY_HOLDER.getResources().addAll(this.libraries);
    }

    /**
     * Takes a snapshot of the documents of a project, as SysON does when a textual editor shows a document: a new
     * resource set holding copies of the documents with the same URIs, identifiers and recorded keywords, referring to the
     * same libraries.
     *
     * @param project
     *            the resource set of a project.
     * @return the snapshot.
     */
    public static ResourceSet snapshot(ResourceSet project) {
        EcoreUtil.Copier copier = new EcoreUtil.Copier();
        List<Resource> documents = project.getResources().stream().filter(resource -> !LIBRARY_HOLDER.getResources().contains(resource)
                && (standardLibraries == null || !standardLibraries.contains(resource))).toList();
        ResourceSet snapshot = new ResourceSetImpl();
        Map<Resource, List<EObject>> copies = new java.util.LinkedHashMap<>();
        for (Resource document : documents) {
            copies.put(document, new ArrayList<>(copier.copyAll(document.getContents())));
        }
        copier.copyReferences();
        new ImportedText().copyKeywords(copier);
        copies.forEach((document, roots) -> {
            Resource copy = new XMIResourceImpl(document.getURI());
            copy.getContents().addAll(roots);
            snapshot.getResources().add(copy);
        });
        return snapshot;
    }

    /**
     * Imports a SysML file of the test resources as one document named after the file.
     *
     * @param path
     *            the path of the file in the test resources.
     * @return the resource holding the imported root namespace.
     */
    public Resource loadResource(String path) {
        String documentName = path.substring(path.lastIndexOf('/') + 1);
        return this.load(documentName, read(path));
    }

    /**
     * Imports several files of the test resources as the documents of one version of a project.
     *
     * @param folder
     *            the folder of the version in the test resources.
     * @param documentNames
     *            the file names, each document only referring to the ones before it.
     * @return the documents, in the given order.
     */
    public List<Resource> loadProject(String folder, String... documentNames) {
        ResourceSet project = new ResourceSetImpl();
        List<Resource> documents = new ArrayList<>();
        for (String documentName : documentNames) {
            documents.add(this.load(project, documentName, read(folder + "/" + documentName)));
        }
        return List.copyOf(documents);
    }

    /**
     * Serializes a document back to SysML text, as SysON exports it.
     *
     * @param resource
     *            the document.
     * @return the SysML text.
     */
    public String serialize(Resource resource) {
        List<String> texts = new ArrayList<>();
        for (var root : resource.getContents()) {
            if (root instanceof Element element) {
                texts.add(new SysONTextSerializer().serialize(element));
            }
        }
        return String.join(System.lineSeparator(), texts);
    }

    /**
     * Serializes a document as SysON exports a model that was not imported from text: without the spellings and
     * keywords the import records, every name being computed from the model.
     * <p>
     * A merged model only carries these records for what the merge brought from the draft, so this text tells whether
     * two models are the same regardless of how they were obtained and worded.
     * </p>
     *
     * @param resource
     *            the document.
     * @return the SysML text.
     */
    public String serializeModelOnly(Resource resource) {
        Resource copy = new XMIResourceImpl(resource.getURI());
        copy.getContents().addAll(EcoreUtil.copyAll(resource.getContents()));
        resource.getResourceSet().getResources().add(copy);
        try {
            return this.serialize(copy);
        } finally {
            resource.getResourceSet().getResources().remove(copy);
        }
    }

    /**
     * Imports a serialized document again, failing the test if SysON cannot parse it or resolve its references.
     *
     * @param resource
     *            the document to export and import again.
     * @return the imported copy, in its own project.
     */
    public Resource reimport(Resource resource) {
        return this.load(resource.getURI().lastSegment(), this.serialize(resource));
    }

    /**
     * Finds an element of a document by its qualified name.
     *
     * @param resource
     *            the document.
     * @param qualifiedName
     *            the qualified name of the element.
     * @return the element, if any.
     */
    public static Optional<Element> find(Resource resource, String qualifiedName) {
        List<Element> found = new ArrayList<>();
        resource.getAllContents().forEachRemaining(object -> {
            if (object instanceof Element element && Objects.equals(qualifiedName, element.getQualifiedName())) {
                found.add(element);
            }
        });
        return found.stream().findFirst();
    }

    /**
     * Indexes the named elements of documents by metaclass and qualified name, leaving out ambiguous names, to check
     * that elements survive a merge.
     *
     * @param resources
     *            the documents.
     * @return the named elements.
     */
    public static Map<String, Element> namedElements(List<Resource> resources) {
        Map<String, Element> elements = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        for (Resource resource : resources) {
            resource.getAllContents().forEachRemaining(object -> {
                if (object instanceof Element element && element.getDeclaredName() != null && element.getQualifiedName() != null) {
                    String key = element.eClass().getName() + " " + element.getQualifiedName();
                    if (elements.put(key, element) != null) {
                        ambiguous.add(key);
                    }
                }
            });
        }
        ambiguous.forEach(elements::remove);
        return elements;
    }

    /**
     * Lists the references of a document that leave its project, such as references to another version of the
     * project or to a removed element. References to the libraries are fine.
     *
     * @param resource
     *            the document.
     * @return a description of each foreign reference.
     */
    public static List<String> foreignReferences(Resource resource) {
        List<String> foreign = new ArrayList<>();
        resource.getAllContents().forEachRemaining(object -> {
            for (EReference reference : object.eClass().getEAllReferences()) {
                if (!reference.isDerived() && !reference.isContainment() && !reference.isContainer() && object.eIsSet(reference)) {
                    Object value = object.eGet(reference, false);
                    List<?> values = List.of();
                    if (value instanceof List<?> list) {
                        values = list;
                    } else if (value != null) {
                        values = List.of(value);
                    }
                    for (Object target : values) {
                        if (target instanceof EObject referenced && !isInProjectOrLibraries(referenced, resource)) {
                            foreign.add(object.eClass().getName() + "." + reference.getName() + " -> " + referenced);
                        }
                    }
                }
            }
        });
        return foreign;
    }

    private static boolean isInProjectOrLibraries(EObject referenced, Resource document) {
        Resource target = referenced.eResource();
        return target != null && (target.getResourceSet() == document.getResourceSet() || target.getResourceSet() == LIBRARY_HOLDER);
    }

    /**
     * Reads a file of the test resources.
     *
     * @param path
     *            the path of the file in the test resources.
     * @return its content.
     */
    public static String read(String path) {
        try (InputStream input = SysMLTextualDocuments.class.getClassLoader().getResourceAsStream(path)) {
            Objects.requireNonNull(input, path);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            return fail("Cannot read " + path, exception);
        }
    }

}
