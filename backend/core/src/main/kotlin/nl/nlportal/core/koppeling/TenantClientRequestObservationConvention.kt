/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package nl.nlportal.core.koppeling

import io.micrometer.common.KeyValue
import io.micrometer.common.KeyValues
import nl.nlportal.core.tenancy.OinMdcBridge
import nl.nlportal.core.tenancy.TenantServerRequestObservationConvention
import org.slf4j.MDC
import org.springframework.web.reactive.function.client.ClientRequestObservationContext
import org.springframework.web.reactive.function.client.DefaultClientRequestObservationConvention

/**
 * Voegt de tenant (OIN) toe als label aan de uitgaande HTTP-observaties (`http.client.requests`), zodat een trage of falende bron per
 * gemeente zichtbaar is. De OIN komt uit de MDC die [OinMdcBridge] tijdens het request vult; zonder request is hij `none`.
 */
class TenantClientRequestObservationConvention : DefaultClientRequestObservationConvention() {
    override fun getLowCardinalityKeyValues(context: ClientRequestObservationContext): KeyValues = super.getLowCardinalityKeyValues(context).and(KeyValue.of(TenantServerRequestObservationConvention.OIN_LABEL, MDC.get(OinMdcBridge.MDC_SLEUTEL) ?: TenantServerRequestObservationConvention.GEEN_TENANT))
}