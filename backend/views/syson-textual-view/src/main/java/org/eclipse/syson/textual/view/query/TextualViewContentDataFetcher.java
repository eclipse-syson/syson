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
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.graphql.api.IDataFetcherWithFieldCoordinates;
import org.eclipse.sirius.components.graphql.api.IEditingContextDispatcher;
import org.eclipse.sirius.components.representations.Message;
import org.springframework.beans.factory.annotation.Value;

import graphql.GraphqlErrorBuilder;
import graphql.execution.DataFetcherResult;
import graphql.schema.DataFetchingEnvironment;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Reads a textual view in its editing context. When the view cannot be read, the reason is returned as a GraphQL error
 * for the editor to show.
 *
 * @author cbrun
 */
@QueryDataFetcher(type = "EditingContext", field = "textualViewContent")
public class TextualViewContentDataFetcher implements IDataFetcherWithFieldCoordinates<CompletableFuture<DataFetcherResult<TextualViewContentPayload>>> {

    private final IEditingContextDispatcher dispatcher;

    private final boolean enabled;

    public TextualViewContentDataFetcher(IEditingContextDispatcher dispatcher, @Value("${org.eclipse.syson.experimental.textual.representation.enabled:false}") boolean enabled) {
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.enabled = enabled;
    }

    @Override
    public CompletableFuture<DataFetcherResult<TextualViewContentPayload>> get(DataFetchingEnvironment environment) {
        if (!this.enabled) {
            return CompletableFuture.completedFuture(null);
        }
        String representationId = environment.getArgument("representationId");
        var input = new TextualViewContentInput(UUID.randomUUID(), UUID.fromString(representationId));
        return this.dispatcher.dispatchQuery(environment.getSource(), input)
                .flatMap(payload -> {
                    if (payload instanceof PreparedTextualViewPayload prepared) {
                        return Mono.fromSupplier(prepared.render()).subscribeOn(Schedulers.boundedElastic());
                    }
                    return Mono.just(payload);
                })
                .map(payload -> this.toResult(environment, payload))
                .toFuture();
    }

    /**
     * Returns the content of the view, or the messages explaining why it is unavailable as errors.
     */
    private DataFetcherResult<TextualViewContentPayload> toResult(DataFetchingEnvironment environment, IPayload payload) {
        var result = DataFetcherResult.<TextualViewContentPayload> newResult();
        if (payload instanceof TextualViewContentPayload content) {
            result.data(content);
        } else if (payload instanceof ErrorPayload error) {
            error.messages().stream().map(Message::body).forEach(body -> result.error(GraphqlErrorBuilder.newError(environment).message(body).build()));
        }
        return result.build();
    }
}
