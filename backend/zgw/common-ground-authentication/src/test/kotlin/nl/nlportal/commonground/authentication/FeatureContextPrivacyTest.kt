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
package nl.nlportal.commonground.authentication

import nl.nlportal.portal.authentication.test.JwtBuilder
import dev.openfeature.sdk.EvaluationContext
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlagProperties
import nl.nlportal.core.tenancy.Oin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The evaluation context built from the real citizen and company authentications holds no BSN or KVK number. */
class FeatureContextPrivacyTest {
    private val OIN = Oin("00000099000000000001")

    private val factory =
        FeatureContextFactory(
            FeatureFlagProperties.Context(),
        )

    @Test
    fun `a citizen's BSN never reaches the evaluation context`() {
        val authentication = JwtBuilder().vertegenwoordigdeBsn(BSN).buildAuthentication()

        val context = factory.create(OIN, authentication)

        assertEquals("bsn", context.getValue(FeatureContextFactory.USER_TYPE).asString())
        assertNoneOf(context, BSN)
    }

    @Test
    fun `a company's KVK number never reaches the evaluation context`() {
        val authentication = JwtBuilder().vertegenwoordigdeKvk(KVK).buildAuthentication()

        val context = factory.create(OIN, authentication)

        assertEquals("kvk", context.getValue(FeatureContextFactory.USER_TYPE).asString())
        assertNoneOf(context, KVK)
    }

    @Test
    fun `the context holds no user id and neither the subject nor name`() {
        val context = factory.create(OIN, JwtBuilder().vertegenwoordigdeBsn(BSN).buildAuthentication())

        assertNull(context.targetingKey)
        assertEquals(
            setOf(FeatureContextFactory.TENANT, FeatureContextFactory.USER_TYPE),
            context.keySet(),
        )
        assertNoneOf(context, JwtBuilder.SUBJECT)
    }

    private fun assertNoneOf(
        context: EvaluationContext,
        vararg personalData: String,
    ) {
        val values = listOfNotNull(context.targetingKey) + context.asObjectMap().values.map { it.toString() }
        personalData.forEach { data ->
            assertFalse(values.any { it.contains(data) }, "'$data' found in evaluation context: $values")
        }
    }

    private companion object {
        const val BSN = "999990755"
        const val KVK = "69599084"
    }
}