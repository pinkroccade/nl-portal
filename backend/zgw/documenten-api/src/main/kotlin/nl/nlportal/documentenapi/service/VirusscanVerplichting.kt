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
package nl.nlportal.documentenapi.service

/**
 * Of uploads in deze omgeving alleen met virusscan worden aangenomen (#866). De module die uploads aanneemt levert deze
 * bean; de readiness-indicator van ClamAV (#887) telt alleen mee als het antwoord `true` is. Zonder bean is de scan niet
 * verplicht.
 */
fun interface VirusscanVerplichting {
    fun verplicht(): Boolean
}