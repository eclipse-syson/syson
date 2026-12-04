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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.eclipse.sirius.components.annotations.spring.graphql.QueryDataFetcher;
import org.eclipse.sirius.components.graphql.api.IDataFetcherWithFieldCoordinates;
import org.eclipse.sirius.components.graphql.api.IEditingContextDispatcher;
import org.springframework.beans.factory.annotation.Value;

import graphql.schema.DataFetchingEnvironment;

/**
 * Reads a textual view in its editing context.
 *
 * @author cbrun
 */
@QueryDataFetcher(type = "EditingContext", field = "textualViewContent")
public class TextualViewContentDataFetcher implements IDataFetcherWithFieldCoordinates<CompletableFuture<String>> {

    private final IEditingContextDispatcher dispatcher;

    private final boolean enabled;

    public TextualViewContentDataFetcher(IEditingContextDispatcher dispatcher, @Value("${org.eclipse.syson.experimental.textual.representation.enabled:false}") boolean enabled) {
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.enabled = enabled;
    }

    @Override
    public CompletableFuture<String> get(DataFetchingEnvironment environment) {
        if (!this.enabled) {
            return CompletableFuture.completedFuture(null);
        }
        String representationId = environment.getArgument("representationId");
        var input = new TextualViewContentInput(UUID.randomUUID(), UUID.fromString(representationId));
        return this.dispatcher.dispatchQuery(environment.getSource(), input)
                .ofType(TextualViewContentPayload.class)
                .map(TextualViewContentPayload::text)
                .toFuture();
    }
}
