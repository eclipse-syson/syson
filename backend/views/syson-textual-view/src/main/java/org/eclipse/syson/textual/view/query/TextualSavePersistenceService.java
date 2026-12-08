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

import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.events.ICause;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * Lets a textual save persist before publishing its semantic change. The change still refreshes the representations.
 *
 * @author cbrun
 */
@Primary
@Service
public class TextualSavePersistenceService implements IEditingContextPersistenceService {

    private final IEditingContextPersistenceService delegate;

    public TextualSavePersistenceService(@Qualifier("editingContextPersistenceService") IEditingContextPersistenceService delegate) {
        this.delegate = Objects.requireNonNull(delegate);
    }

    @Override
    public void persist(ICause cause, IEditingContext editingContext) {
        if (!(cause instanceof PersistedSave)) {
            this.delegate.persist(cause, editingContext);
        }
    }

    /** The cause of a refresh for a textual change that is already committed. */
    public record PersistedSave(UUID id) implements ICause {
    }
}
