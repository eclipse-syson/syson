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

import org.eclipse.sirius.components.annotations.spring.graphql.QueryDataFetcher;
import org.eclipse.sirius.components.graphql.api.IDataFetcherWithFieldCoordinates;
import org.springframework.beans.factory.annotation.Value;

import graphql.schema.DataFetchingEnvironment;

/**
 * Provides the revision of a document in the requested editing context.
 *
 * @author cbrun
 */
@QueryDataFetcher(type = "EditingContext", field = "textualDocumentRevision")
public class TextualDocumentRevisionDataFetcher implements IDataFetcherWithFieldCoordinates<String> {

    private final TextualDocumentRevisionService revisionService;

    private final boolean enabled;

    public TextualDocumentRevisionDataFetcher(TextualDocumentRevisionService revisionService, @Value("${org.eclipse.syson.experimental.textual.representation.enabled:false}") boolean enabled) {
        this.revisionService = Objects.requireNonNull(revisionService);
        this.enabled = enabled;
    }

    @Override
    public String get(DataFetchingEnvironment environment) {
        if (!this.enabled) {
            return null;
        }
        String contextId = environment.getSource();
        String documentId = environment.getArgument("documentId");
        return this.revisionService.getRevision(contextId, documentId);
    }
}
