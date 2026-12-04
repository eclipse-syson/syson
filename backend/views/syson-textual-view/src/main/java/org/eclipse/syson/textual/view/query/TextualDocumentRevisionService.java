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

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reads the persisted document timestamp without loading or serializing its content.
 *
 * @author cbrun
 */
@Service
public class TextualDocumentRevisionService {

    private final JdbcClient jdbcClient;

    public TextualDocumentRevisionService(JdbcClient jdbcClient) {
        this.jdbcClient = Objects.requireNonNull(jdbcClient);
    }

    public String getRevision(String contextId, String documentId) {
        return this.jdbcClient.sql("SELECT last_modified_on FROM document WHERE semantic_data_id = :context AND id = :document")
                .param("context", UUID.fromString(contextId))
                .param("document", UUID.fromString(documentId))
                .query((row, index) -> row.getTimestamp(1).toInstant().toString())
                .optional()
                .orElse(null);
    }
}
