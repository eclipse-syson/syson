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

import java.util.Objects;

import org.eclipse.sirius.components.annotations.spring.graphql.SubscriptionDataFetcher;
import org.eclipse.sirius.components.capabilities.api.ICapabilityEvaluator;
import org.eclipse.sirius.components.graphql.api.IDataFetcherWithFieldCoordinates;
import org.eclipse.sirius.web.application.capability.SiriusWebCapabilities;
import org.eclipse.sirius.web.application.library.services.api.ILibraryEditingContextService;
import org.eclipse.sirius.web.application.project.services.api.IProjectEditingContextService;
import org.springframework.beans.factory.annotation.Value;

import graphql.schema.DataFetchingEnvironment;
import reactor.core.publisher.Flux;

/**
 * Streams semantic revisions for a project or library the viewer can access.
 *
 * @author cbrun
 */
@SubscriptionDataFetcher(type = "Subscription", field = "textualProjectRevision")
public class TextualProjectRevisionDataFetcher implements IDataFetcherWithFieldCoordinates<Flux<TextualProjectRevision>> {

    private final TextualDocumentRevisionService revisions;

    private final IProjectEditingContextService projects;

    private final ILibraryEditingContextService libraries;

    private final ICapabilityEvaluator capabilities;

    private final boolean enabled;

    public TextualProjectRevisionDataFetcher(TextualDocumentRevisionService revisions, IProjectEditingContextService projects,
            ILibraryEditingContextService libraries, ICapabilityEvaluator capabilities,
            @Value("${org.eclipse.syson.experimental.textual.representation.enabled:false}") boolean enabled) {
        this.revisions = Objects.requireNonNull(revisions);
        this.projects = Objects.requireNonNull(projects);
        this.libraries = Objects.requireNonNull(libraries);
        this.capabilities = Objects.requireNonNull(capabilities);
        this.enabled = enabled;
    }

    @Override
    public Flux<TextualProjectRevision> get(DataFetchingEnvironment environment) {
        String contextId = environment.getArgument("editingContextId");
        if (!this.enabled || !this.canView(contextId)) {
            return Flux.empty();
        }
        return this.revisions.subscribe(contextId);
    }

    private boolean canView(String contextId) {
        var project = this.projects.getProjectId(contextId);
        if (project.isPresent()) {
            return this.capabilities.hasCapability(SiriusWebCapabilities.PROJECT, project.get(), SiriusWebCapabilities.Project.VIEW);
        }
        return this.libraries.getLibraryIdentifier(contextId)
                .map(library -> this.capabilities.hasCapability(SiriusWebCapabilities.LIBRARY, library, SiriusWebCapabilities.Library.VIEW))
                .orElse(false);
    }
}
