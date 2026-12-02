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
package nl.nlportal.keycloak;

import java.util.List;
import org.keycloak.broker.oidc.OIDCIdentityProvider;
import org.keycloak.broker.oidc.OIDCIdentityProviderFactory;
import org.keycloak.broker.oidc.mappers.AbstractClaimMapper;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.broker.provider.IdentityBrokerException;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.RealmModel;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.representations.JsonWebToken;

/**
 * zet een claim van het gevalideerde ID-token van een OIDC-koppeling (de wallet) in een gebruikerssessie-notitie.
 * Anders dan de ingebouwde {@code oidc-user-session-note-idp-mapper} zet deze mapper bij elke login de notitie, leeg
 * als de claim ontbreekt. De claim komt alleen uit het ID-token, nooit uit het access token of de ongetekende
 * userinfo-respons waar {@code getClaimValue(context, naam)} ook in zoekt. De claim moet een enkele tekstwaarde zijn;
 * een lijst of ander type laat de login falen.
 *
 * <p>BSN-kwalificatie (#550), voor een DigiD-broker via OIDC zoals Signicat, waar geen SAML-assertie met een
 * {@code NameQualifier} binnenkomt: is {@code qualifier.claim} ingesteld (bijvoorbeeld {@code nin_type}), dan moet die
 * claim in het ID-token een tekstwaarde zijn die exact gelijk is aan {@code qualifier.value} (bijvoorbeeld
 * {@code BSN}), zodra de waardeclaim een waarde heeft. Een andere, ontbrekende of niet-tekstuele kwalificatie, of een
 * ontbrekende {@code qualifier.value}, laat de login falen. Alleen {@code qualifier.toets=uit} (exacte waarde) zet de
 * toets uit, bedoeld voor ontwikkeling. Een weigering is een beveiligingsevent met OIN en uitgever van het token, nooit
 * de waarde of de kwalificatie, want de waarde is het BSN. Zonder {@code qualifier.claim} toetst de mapper niets
 * (voor niet-BSN-claims zoals {@code acr}).
 */
public class OidcClaimToSessionNoteMapper extends SessionNoteMapper {
    public static final String PROVIDER_ID = "nlportal-oidc-claim-note-mapper";
    public static final String CLAIM_NAME = "claim.name";
    public static final String QUALIFIER_CLAIM = "qualifier.claim";
    public static final String QUALIFIER_VALUE = "qualifier.value";
    public static final String QUALIFIER_CHECK = "qualifier.toets";
    /** De enige waarde van {@link #QUALIFIER_CHECK} die de toets uitzet; elke andere waarde laat hem aan. */
    public static final String CHECK_OFF = "uit";
    public static final String OIN = "oin";

    @Override
    public String[] getCompatibleProviders() {
        return new String[] {OIDCIdentityProviderFactory.PROVIDER_ID};
    }

    @Override
    public String getDisplayType() {
        return "OIDC Claim to User Session Note (wissend)";
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public String getHelpText() {
        return "Zet de waarde van een claim van het ID-token in een sessienotitie, bij elke login (leeg als de claim ontbreekt).";
    }

    @Override
    protected List<ProviderConfigProperty> sourceProperties() {
        return List.of(
                property(CLAIM_NAME, "Claimnaam", "Naam van de claim in het ID-token."),
                property(
                        QUALIFIER_CLAIM,
                        "Kwalificatieclaim",
                        "Als ingesteld (bij een BSN-claim, bijvoorbeeld nin_type): deze claim van het ID-token moet exact de vereiste waarde hebben; anders faalt de login."),
                property(QUALIFIER_VALUE, "Vereiste kwalificatiewaarde", "De waarde die de kwalificatieclaim moet hebben (BSN: BSN)."),
                property(
                        QUALIFIER_CHECK,
                        "BSN-toets uitzetten",
                        "Alleen de waarde \"uit\" zet de kwalificatietoets uit (alleen ontwikkeling); anders is hij aan zodra een kwalificatieclaim is ingesteld."),
                property(OIN, "OIN van de gemeente", "Voor het beveiligingsevent bij een geweigerde kwalificatie (geen geheim)."));
    }

    @Override
    protected String readValue(IdentityProviderMapperModel model, BrokeredIdentityContext context) {
        String name = required(model, CLAIM_NAME);
        if (!(context.getContextData().get(OIDCIdentityProvider.VALIDATED_ID_TOKEN) instanceof JsonWebToken idToken)) {
            return null;
        }
        Object value = AbstractClaimMapper.getClaimValue(idToken, name);
        if (value == null) return "";
        if (!(value instanceof String s)) throw new IdentityBrokerException("Claim " + name + " is geen enkele tekstwaarde");
        if (!s.isEmpty()) checkQualification(model, idToken);
        return s;
    }

    // Fail-closed (#550): alleen de exacte waarde "uit" zet de toets uit. De waarde zelf komt nooit in een melding: dat is het BSN.
    private static void checkQualification(IdentityProviderMapperModel model, JsonWebToken idToken) {
        String claim = model.getConfig().get(QUALIFIER_CLAIM);
        if (claim == null || claim.isBlank() || CHECK_OFF.equals(model.getConfig().get(QUALIFIER_CHECK))) return;
        String wanted = required(model, QUALIFIER_VALUE);
        if (!(AbstractClaimMapper.getClaimValue(idToken, claim) instanceof String actual) || !wanted.equals(actual)) {
            throw new QualificationException(required(model, CLAIM_NAME));
        }
    }

    @Override
    protected void refused(
            RealmModel realm, IdentityProviderMapperModel model, BrokeredIdentityContext context, IdentityBrokerException cause) {
        if (!(cause instanceof QualificationException)) return;
        String issuer = context.getContextData().get(OIDCIdentityProvider.VALIDATED_ID_TOKEN) instanceof JsonWebToken token
                ? token.getIssuer()
                : null;
        // Alleen vaste velden en veilige tekens: de uitgever komt uit een extern token (logregelvervalsing).
        SECURITY.warnf(
                "beveiligingsevent type=login_geweigerd reden=bsn_kwalificatie oin=%s realm=%s koppeling=%s actor=%s claim=%s",
                clean(model.getConfig().get(OIN)),
                clean(realm == null ? null : realm.getName()),
                clean(context.getIdpConfig() == null ? null : context.getIdpConfig().getAlias()),
                clean(issuer),
                clean(model.getConfig().get(CLAIM_NAME)));
    }

    /** De claim draagt niet de vereiste kwalificatie; het bericht noemt de waarde bewust niet. */
    private static final class QualificationException extends IdentityBrokerException {
        private static final long serialVersionUID = 1L;

        QualificationException(String claim) {
            super("Claim " + claim + " heeft niet de vereiste kwalificatie (geen BSN); de login wordt geweigerd");
        }
    }
}
