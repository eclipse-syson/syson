/*******************************************************************************
 * Copyright (c) 2023, 2026 Obeo.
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
package org.eclipse.syson.services;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.eclipse.syson.services.helpers.DeletionPlan;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.SysmlPackage;
import org.springframework.stereotype.Service;

/**
 * Deletion-related Java services used by SysON representations.
 *
 * @author arichard
 */
@Service
public class DeleteService {

    private final IDeletionMessageService messageService;

    private final IFeedbackMessageService feedbackMessageService;

    /**
     * Creates a deletion service that publishes semantic deletion warnings.
     *
     * @param feedbackMessageService
     *            the non-null service receiving messages
     * @param messageService
     *            the non-null provider of customizable deletion messages
     */
    public DeleteService(IFeedbackMessageService feedbackMessageService, IDeletionMessageService messageService) {
        this.messageService = Objects.requireNonNull(messageService);
        this.feedbackMessageService = Objects.requireNonNull(feedbackMessageService);
    }

    /**
     * Deletes the requested element and affected related elements using a {@link DeletionPlan}. If the affected
     * dependency graph contains a cycle involving a feature outside the final deletion scope, leaves the model
     * unchanged and reports the cycle through feedback. Fully deleted cycles do not prevent deletion.
     * A selected intermediate parameter may remain in its original slot with its local configuration cleared.
     *
     * @param element
     *            the non-null element requested for deletion
     * @return the requested element, unchanged when deletion is cancelled
     */
    public EObject deleteFromModel(Element element) {
        List<Feature> cycle = new DeletionPlan(element, this.feedbackMessageService, this.messageService).execute();
        if (!cycle.isEmpty()) {
            String cyclePath = cycle.stream().map(this::getElementLocation).collect(Collectors.joining(" -> "));
            String message = this.messageService.getDeletionCancelledByRedefinitionCycleMessage(this.getElementLocation(element), cyclePath);
            this.feedbackMessageService.addFeedbackMessage(new Message(message, MessageLevel.WARNING));
        }
        return element;
    }

    /**
     * Gets an anonymous element's metaclass and one-based position among siblings of that metaclass.
     *
     * @param element
     *            the non-null unnamed element to locate
     * @return the anonymous segment identifying the element in its owning namespace or resource
     */
    private String getAnonymousElementName(Element element) {
        Element owner = element.getOwner();
        List<? extends EObject> siblings = List.of();
        if (owner instanceof Namespace namespace) {
            siblings = namespace.getOwnedMember();
        } else if (element.eContainer() != null) {
            siblings = element.eContainer().eContents();
        } else if (element.eResource() != null) {
            siblings = element.eResource().getContents();
        }
        int position = 1;
        for (EObject sibling : siblings) {
            if (sibling == element) {
                break;
            }
            if (sibling.eClass() == element.eClass()) {
                position++;
            }
        }
        return "<%s#%d>".formatted(element.eClass().getName(), position);
    }

    /**
     * Gets a document-qualified containment path using declared names. Avoids name inference through the invalid
     * redefinition graph and identifies anonymous segments by metaclass and sibling position.
     *
     * @param element
     *            the non-null selected element or cycle participant to locate
     * @return the document label or URI followed by the qualified containment path
     */
    private String getElementLocation(Element element) {
        Deque<String> segments = new ArrayDeque<>();
        Element current = element;
        while (current != null) {
            String name = current.getDeclaredName();
            if (current.eClass() == SysmlPackage.eINSTANCE.getNamespace() && current.getOwner() == null && (name == null || name.isBlank())) {
                break;
            }
            if (name == null || name.isBlank()) {
                name = this.getAnonymousElementName(current);
            }
            segments.addFirst(name);
            current = current.getOwner();
        }
        Resource resource = element.eResource();
        String document = "<no document>";
        if (resource != null) {
            document = resource.eAdapters().stream()
                    .filter(ResourceMetadataAdapter.class::isInstance)
                    .map(ResourceMetadataAdapter.class::cast)
                    .map(ResourceMetadataAdapter::getName)
                    .findFirst()
                    .orElseGet(() -> Objects.toString(resource.getURI(), "<no document>"));
        }
        return document + "/" + String.join("::", segments);
    }
}
