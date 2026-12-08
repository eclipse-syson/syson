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
package org.eclipse.syson.textual.view.description;

import java.util.Optional;

import org.eclipse.sirius.components.collaborative.api.IRepresentationImageProvider;
import org.springframework.stereotype.Service;

/**
 * Supplies the workbench icon for textual representations.
 *
 * @author cbrun
 */
@Service
public class TextualViewImageProvider implements IRepresentationImageProvider {

    @Override
    public Optional<String> getImageURL(String kind) {
        if (TextualViewDescription.KIND.equals(kind)) {
            return Optional.of("/icons/TextualEditor.svg");
        }
        return Optional.empty();
    }
}
