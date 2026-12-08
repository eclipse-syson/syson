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

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.SemanticData;

/**
 * The persisted project and document revisions used by textual editors.
 *
 * @author cbrun
 */
public record TextualProjectRevision(String revision, List<DocumentRevision> documents, List<String> libraries) {

    private static final DateTimeFormatter REVISION = new DateTimeFormatterBuilder().appendInstant(6).toFormatter();

    public static TextualProjectRevision from(SemanticData semanticData) {
        var documents = semanticData.getDocuments().stream()
                .map(document -> new DocumentRevision(document.getId().toString(), databaseTimestamp(document.getLastModifiedOn()).toString()))
                .toList();
        var libraries = semanticData.getDependencies().stream().map(dependency -> dependency.dependencySemanticDataId().getId().toString()).sorted().toList();
        return new TextualProjectRevision(REVISION.format(databaseTimestamp(semanticData.getLastModifiedOn())), documents, libraries);
    }

    /** PostgreSQL rounds timestamps to microsecond precision. */
    private static Instant databaseTimestamp(Instant timestamp) {
        return timestamp.plusNanos(500).truncatedTo(ChronoUnit.MICROS);
    }

    public String documentRevision(String documentId) {
        return this.documents.stream().filter(document -> document.documentId().equals(documentId)).map(DocumentRevision::revision).findFirst().orElse(null);
    }

    /** Revision of one document in the project. */
    public record DocumentRevision(String documentId, String revision) {
    }
}
