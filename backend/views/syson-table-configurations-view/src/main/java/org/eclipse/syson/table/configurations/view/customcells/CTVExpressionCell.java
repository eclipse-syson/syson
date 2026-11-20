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
package org.eclipse.syson.table.configurations.view.customcells;

import java.util.UUID;

import org.eclipse.sirius.components.representations.IProps;
import org.eclipse.sirius.components.tables.ICell;

/**
 * A cell opening the SysML expression editor for its target attribute.
 *
 * @author Jerome Gout
 */
public record CTVExpressionCell(UUID id, String descriptionId, UUID columnId, String targetObjectId, String value, boolean hasLocalExpression) implements ICell, IProps {

    public static final String TYPE = "CTV_EXPRESSION";

    @Override
    public UUID getId() {
        return this.id;
    }

    @Override
    public String getDescriptionId() {
        return this.descriptionId;
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public UUID getColumnId() {
        return this.columnId;
    }

    @Override
    public String getTargetObjectId() {
        return this.targetObjectId;
    }

    @Override
    public String getTargetObjectKind() {
        return "";
    }

    @Override
    public String getTooltipValue() {
        return "Edit Expression";
    }
}
