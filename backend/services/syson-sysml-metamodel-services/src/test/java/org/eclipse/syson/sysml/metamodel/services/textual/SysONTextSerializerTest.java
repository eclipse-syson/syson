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
package org.eclipse.syson.sysml.metamodel.services.textual;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Test class for {@link SysONTextSerializer}.
 *
 * @author cbrun
 */
public class SysONTextSerializerTest {

    /**
     * SysON stores the variability of a usage, which users can set in the details view, while the OMG metamodel the
     * text is written from derives it.
     */
    @Test
    @DisplayName("GIVEN a usage whose variability is set, WHEN writing its package, THEN the usage is written")
    public void writesVariableUsage() {
        var builder = new ModelBuilder();
        Package root = builder.createWithName(Package.class, "P");
        PartUsage part = builder.createInWithName(PartUsage.class, root, "p");
        part.setIsVariable(true);

        assertThat(new SysONTextSerializer().serialize(root)).contains("part p;");
    }
}
