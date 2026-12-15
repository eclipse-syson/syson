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
package org.eclipse.syson.textual.view.query;

import java.util.Map;
import java.util.UUID;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EContentAdapter;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.syson.textual.view.query.TextualDocumentUndoRedo.DocumentHeader;

/**
 * Tracks document changes without observing nested model elements.
 *
 * @author arichard
 */
final class TextualDocumentChangeTracker extends EContentAdapter {

    private Map<String, UUID> removedViews = Map.of();
    private Map<Resource, DocumentHeader> savedHeaders = Map.of();
    private long revision;
    private long inspectedRevision;

    /** Finds the tracker attached when the editing context was loaded. */
    static TextualDocumentChangeTracker find(ResourceSet resourceSet) {
        return (TextualDocumentChangeTracker) EcoreUtil.getExistingAdapter(resourceSet, TextualDocumentChangeTracker.class);
    }

    /** Identifies this tracker to EMF. */
    @Override
    public boolean isAdapterForType(Object type) {
        return type == TextualDocumentChangeTracker.class;
    }

    /** Detects document renames, including extensions that change the adapter without an EMF notification. */
    boolean hasChanges() {
        return this.revision != this.inspectedRevision || this.savedHeaders.values().stream().anyMatch(DocumentHeader::isRenamed);
    }

    /** Returns the revision associated with the current document snapshot. */
    long revision() {
        return this.revision;
    }

    /** Acknowledges the snapshot while leaving later changes pending. */
    void markInspected(long inspected) {
        this.inspectedRevision = Math.max(this.inspectedRevision, inspected);
    }

    /** Tracks resource membership and changes to root eligibility or identity. */
    @Override
    public void notifyChanged(Notification notification) {
        if (!notification.isTouch() && notification.getNotifier() instanceof Resource resource) {
            int feature = notification.getFeatureID(Resource.class);
            if (feature == Resource.RESOURCE__URI || feature == Resource.RESOURCE__CONTENTS && this.isDocument(resource)) {
                this.revision++;
            }
        } else if (notification.getNotifier() instanceof ResourceSet) {
            super.notifyChanged(notification);
        }
    }

    /** Attaches to the resource itself so nested changes do not invoke the tracker. */
    @Override
    protected void setTarget(Resource resource) {
        this.basicSetTarget(resource);
        if (this.isDocument(resource)) {
            this.revision++;
        }
    }

    /** Invalidates the snapshot when a project resource is detached. */
    @Override
    protected void unsetTarget(Resource resource) {
        this.basicUnsetTarget(resource);
        if (this.isDocument(resource)) {
            this.revision++;
        }
    }

    /** Checks whether the resource can be persisted as a document. */
    private boolean isDocument(Resource resource) {
        return resource.getURI() != null && IEMFEditingContext.RESOURCE_SCHEME.equals(resource.getURI().scheme());
    }

    /** Publishes the snapshot only once its document and metadata writes commit. */
    void committed(Map<Resource, DocumentHeader> headers, Map<String, UUID> previousViewIds, long inspected) {
        this.removedViews = previousViewIds;
        this.savedHeaders = Map.copyOf(headers);
        this.markInspected(inspected);
    }

    /** Returns prior view identifiers retained for undo. */
    Map<String, UUID> removedViews() {
        return this.removedViews;
    }

    /** Returns the committed document headers. */
    Map<Resource, DocumentHeader> savedHeaders() {
        return this.savedHeaders;
    }
}
