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

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.sysml.Documentation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;

/**
 * Edits a document through the model API, as a SysON user does in diagrams and forms, while another user edits the same
 * document as text.
 * <p>
 * Created elements get new identifiers and no recorded wording, like the elements SysON creates. Deleting an element
 * also deletes the relationships of the document that refer to it, such as the typings of its usages.
 * </p>
 *
 * @author cbrun
 */
final class SysMLModelEdits {

    private final Resource document;

    SysMLModelEdits(Resource document) {
        this.document = document;
    }

    /**
     * Finds an element of the edited document, failing the test if it is missing.
     */
    Element element(String qualifiedName) {
        return SysMLTextualDocuments.find(this.document, qualifiedName).orElseThrow(() -> new AssertionError("No element " + qualifiedName));
    }

    SysMLModelEdits rename(String qualifiedName, String name) {
        return this.rename(this.element(qualifiedName), name);
    }

    SysMLModelEdits rename(Element element, String name) {
        element.setDeclaredName(name);
        return this;
    }

    SysMLModelEdits addPartDefinition(String owner, String name) {
        return this.addPartDefinition(this.element(owner), name);
    }

    SysMLModelEdits addPartDefinition(Element owner, String name) {
        PartDefinition definition = this.identified(SysmlFactory.eINSTANCE.createPartDefinition());
        definition.setDeclaredName(name);
        this.own(owner, definition);
        return this;
    }

    /**
     * Adds a part usage, composite when owned by a definition or a usage as the text {@code part name : Type;} would
     * give, and typed when a type is given.
     */
    SysMLModelEdits addPart(String owner, String name, String type) {
        Type typeElement = null;
        if (type != null) {
            typeElement = (Type) this.element(type);
        }
        return this.addPart(this.element(owner), name, typeElement);
    }

    SysMLModelEdits addPart(Element owner, String name, Type type) {
        PartUsage part = this.identified(SysmlFactory.eINSTANCE.createPartUsage());
        part.setDeclaredName(name);
        part.setIsComposite(owner instanceof Type);
        this.own(owner, part);
        if (type != null) {
            FeatureTyping typing = this.identified(SysmlFactory.eINSTANCE.createFeatureTyping());
            typing.setTypedFeature(part);
            typing.setType(type);
            part.getOwnedRelationship().add(typing);
        }
        return this;
    }

    SysMLModelEdits retype(String feature, String type) {
        Feature typed = (Feature) this.element(feature);
        FeatureTyping typing = typed.getOwnedRelationship().stream().filter(FeatureTyping.class::isInstance).map(FeatureTyping.class::cast).findFirst()
                .orElseThrow();
        typing.setType((Type) this.element(type));
        return this;
    }

    /**
     * Sets the body of the documentation of an element, adding the documentation if it has none.
     */
    SysMLModelEdits document(String qualifiedName, String body) {
        return this.document(this.element(qualifiedName), body);
    }

    SysMLModelEdits document(Element element, String body) {
        Documentation documentation = element.getOwnedRelationship().stream().flatMap(relationship -> relationship.getOwnedRelatedElement().stream())
                .filter(Documentation.class::isInstance).map(Documentation.class::cast).findFirst().orElse(null);
        if (documentation == null) {
            documentation = this.identified(SysmlFactory.eINSTANCE.createDocumentation());
            OwningMembership membership = this.identified(SysmlFactory.eINSTANCE.createOwningMembership());
            element.getOwnedRelationship().add(0, membership);
            membership.getOwnedRelatedElement().add(documentation);
        }
        documentation.setBody(body);
        return this;
    }

    SysMLModelEdits setAbstract(String qualifiedName, boolean isAbstract) {
        ((Type) this.element(qualifiedName)).setIsAbstract(isAbstract);
        return this;
    }

    /**
     * Moves an element with its membership to the end of another namespace.
     */
    SysMLModelEdits move(String qualifiedName, String newOwner) {
        Relationship membership = this.element(qualifiedName).getOwningRelationship();
        this.element(newOwner).getOwnedRelationship().add(membership);
        return this;
    }

    /**
     * Deletes an element with its membership, its content and the relationships of the document that refer to them.
     */
    SysMLModelEdits delete(String qualifiedName) {
        return this.delete(this.element(qualifiedName));
    }

    SysMLModelEdits delete(Element element) {
        EObject root = element;
        if (element.getOwningRelationship() != null) {
            root = element.getOwningRelationship();
        }
        Set<EObject> deleted = Collections.newSetFromMap(new IdentityHashMap<>());
        deleted.add(root);
        root.eAllContents().forEachRemaining(deleted::add);
        List<EObject> referring = new ArrayList<>();
        this.document.getAllContents().forEachRemaining(object -> {
            if (!deleted.contains(object) && object instanceof Relationship relationship && this.refersTo(relationship, deleted)) {
                referring.add(object);
            }
        });
        referring.forEach(EcoreUtil::remove);
        EcoreUtil.remove(root);
        return this;
    }

    private boolean refersTo(Relationship relationship, Set<EObject> deleted) {
        boolean refers = false;
        for (EReference reference : relationship.eClass().getEAllReferences()) {
            if (!reference.isContainment() && !reference.isContainer() && !reference.isDerived() && relationship.eIsSet(reference)) {
                Object value = relationship.eGet(reference, false);
                if (value instanceof List<?> list) {
                    refers = refers || list.stream().anyMatch(deleted::contains);
                } else {
                    refers = refers || deleted.contains(value);
                }
            }
        }
        return refers;
    }

    /**
     * Gives an element to a namespace with the membership the text would give it: a feature membership for a feature
     * of a type, an owning membership otherwise.
     */
    private void own(Element owner, Element member) {
        Membership membership;
        if (owner instanceof Type && member instanceof Feature) {
            membership = this.identified(SysmlFactory.eINSTANCE.createFeatureMembership());
        } else {
            membership = this.identified(SysmlFactory.eINSTANCE.createOwningMembership());
        }
        ((Namespace) owner).getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(member);
    }

    private <T extends Element> T identified(T element) {
        element.setElementId(UUID.randomUUID().toString());
        return element;
    }
}
