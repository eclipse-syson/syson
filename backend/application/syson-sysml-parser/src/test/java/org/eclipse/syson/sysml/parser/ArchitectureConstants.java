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
package org.eclipse.syson.sysml.parser;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import java.util.Set;

import org.eclipse.syson.sysml.parser.internal.SysMLLexer;
import org.eclipse.syson.sysml.parser.internal.SysMLParser;

/**
 * Constants shared across the parser architecture tests.
 *
 * @author arichard
 */
public final class ArchitectureConstants {
    public static final String SYSON_SYSML_PARSER_ROOT_PACKAGE = "org.eclipse.syson.sysml.parser..";

    private static final Set<String> GENERATED_CLASSES = Set.of(SysMLLexer.class.getName(), SysMLParser.class.getName());

    // ANTLR owns these classes and their nested rule contexts; handwritten parser code remains checked.
    public static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS)
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(SYSON_SYSML_PARSER_ROOT_PACKAGE)
            .that(DescribedPredicate.describe("handwritten classes", javaClass -> GENERATED_CLASSES.stream().noneMatch(generated -> javaClass.getName().equals(generated)
                    || javaClass.getName().startsWith(generated + "$"))));

    /**
     * Prevents instantiation.
     */
    private ArchitectureConstants() {
        // Prevent instantiation
    }
}
