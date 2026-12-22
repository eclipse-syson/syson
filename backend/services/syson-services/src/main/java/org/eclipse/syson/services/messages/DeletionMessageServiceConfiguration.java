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
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * Configures the locale and catalog for semantic deletion messages.
 *
 * @author Arthur Daussy
 */
@Configuration
public class DeletionMessageServiceConfiguration {

    /**
     * Creates the accessor for the SysON deletion catalog.
     *
     * @param locale
     *            the application's message locale
     * @return the accessor resolving messages for the application locale
     */
    @Bean("deletionMessageSourceAccessor")
    public MessageSourceAccessor createDeletionMessageSourceAccessor(@Value("${spring.mvc.locale:en_EN}") Locale locale) {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.addBasenames("messages/syson-deletion");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setDefaultLocale(Locale.ENGLISH);
        return new MessageSourceAccessor(messageSource, locale);
    }
}
