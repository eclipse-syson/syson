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
package org.eclipse.syson.sysml.sync;

import org.eclipse.emf.ecore.resource.ResourceSet;

/**
 * Imports the SysML text of a whole document into the SysON runtime metamodel, for {@link SysMLTextualDraftMerger}.
 * <p>
 * SysON implements it with its parsing service, which keeps this module independent of the application:
 * </p>
 *
 * <pre>
 * ISysMLDraftParser parser = (context, text) -&gt; {
 *     SysMLParsingResult result = parsingService.parseAndLink(context, null, new ByteArrayInputStream(text.getBytes(UTF_8)));
 *     List&lt;String&gt; blocking = result.messages().stream()
 *             .filter(message -&gt; message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
 *             .map(Message::body).toList();
 *     return new SysMLParsedDraft(result.root(), blocking);
 * };
 * </pre>
 *
 * @author cbrun
 */
@FunctionalInterface
public interface ISysMLDraftParser {

    /**
     * Imports a document's text, resolving its references against the given resources and without modifying them.
     *
     * @param context
     *            the resources the text may refer to: the other documents and the libraries.
     * @param text
     *            the SysML text of the whole document.
     * @return the imported root namespace, and the diagnostics that forbid using it.
     */
    SysMLParsedDraft parse(ResourceSet context, String text);
}
