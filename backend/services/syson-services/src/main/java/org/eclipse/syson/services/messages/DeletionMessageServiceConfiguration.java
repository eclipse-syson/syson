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
package org.eclipse.syson.services.messages;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * Configures deletion message overrides with a fallback to SysON's default catalog.
 *
 * @author Arthur Daussy
 */
@Configuration
public class DeletionMessageServiceConfiguration {

    /**
     * Creates the deletion message accessor independently of other application catalogs.
     *
     * @param basenames
     *            optional override catalog basenames, in lookup priority order
     * @param locale
     *            the application's message locale
     * @return the accessor resolving custom messages before the bundled defaults
     */
    @Bean("deletionMessageSourceAccessor")
    public MessageSourceAccessor createDeletionMessageSourceAccessor(@Value("${syson.messages.deletion.basenames:}") String[] basenames,
            @Value("${spring.mvc.locale:en}") Locale locale) {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames(Arrays.stream(basenames).filter(basename -> !basename.isBlank()).toArray(String[]::new));
        messageSource.addBasenames("messages/syson-deletion");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setFallbackToSystemLocale(false);
        return new MessageSourceAccessor(messageSource, locale);
    }
}
