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

import static nl.nlportal.keycloak.MapperTestSupport.mapperModel;
import static nl.nlportal.keycloak.MapperTestSupport.newContext;
import static nl.nlportal.keycloak.MapperTestSupport.sessionNotes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.keycloak.broker.oidc.OIDCIdentityProvider;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.broker.provider.IdentityBrokerException;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.IdentityProviderSyncMode;
import org.keycloak.representations.JsonWebToken;

class OidcClaimToSessionNoteMapperTest {
    private final OidcClaimToSessionNoteMapper mapper = new OidcClaimToSessionNoteMapper();
    private final IdentityProviderMapperModel model = mapperModel("claim.name", "acr", "note", "acr");

    private static BrokeredIdentityContext loginMet(String claim, Object waarde) {
        JsonWebToken token = new JsonWebToken();
        if (claim != null) token.setOtherClaims(claim, waarde);
        BrokeredIdentityContext context = newContext();
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, token);
        return context;
    }

    private void verwerk(BrokeredIdentityContext context) {
        mapper.preprocessFederatedIdentity(null, null, model, context);
    }

    @Test
    void zetDeClaimVanHetIdTokenVanDeWalletInDeSessienotitie() {
        BrokeredIdentityContext context = loginMet("acr", "substantial");

        verwerk(context);

        assertThat(sessionNotes(context)).containsEntry("acr", "substantial");
    }

    @Test
    void gebruiktDeNotitienaamUitDeConfiguratieEnNietDeClaimnaam() {
        BrokeredIdentityContext context = loginMet("acr", "high");

        mapper.preprocessFederatedIdentity(null, null, mapperModel("claim.name", "acr", "note", "niveau"), context);

        assertThat(sessionNotes(context)).containsOnlyKeys("niveau").containsEntry("niveau", "high");
    }

    @Test
    void zetEenLegeNotitieAlsDeClaimOntbreekt() {
        BrokeredIdentityContext context = loginMet(null, null);

        verwerk(context);

        assertThat(sessionNotes(context)).containsEntry("acr", "");
    }

    @Test
    void laatDeLoginFalenBijEenClaimDieGeenTekstwaardeIs() {
        BrokeredIdentityContext lijst = loginMet("acr", List.of("a", "b"));
        BrokeredIdentityContext getal = loginMet("acr", 3);

        assertThatThrownBy(() -> verwerk(lijst))
                .isInstanceOf(IdentityBrokerException.class)
                .hasMessageContaining("acr");
        assertThatThrownBy(() -> verwerk(getal)).isInstanceOf(IdentityBrokerException.class);
    }

    @Test
    void negeertEenClaimDieAlleenInDeOngetekendeUserinfoStaat() {
        // getClaimValue(context, naam) zou ook userinfo raadplegen; alleen het gevalideerde ID-token is te vertrouwen.
        BrokeredIdentityContext context = loginMet(null, null);
        context.getContextData().put(OIDCIdentityProvider.USER_INFO, Map.of("acr", "high"));

        verwerk(context);

        assertThat(sessionNotes(context)).containsEntry("acr", "");
    }

    @Test
    void negeertEenClaimDieAlleenInHetAccessTokenStaat() {
        BrokeredIdentityContext context = loginMet(null, null);
        JsonWebToken accessToken = new JsonWebToken();
        accessToken.setOtherClaims("acr", "high");
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN, accessToken);

        verwerk(context);

        assertThat(sessionNotes(context)).containsEntry("acr", "");
    }

    @Test
    void laatDeLoginFalenZonderGevalideerdIdTokenEnZonderEerderGezetteWaarde() {
        BrokeredIdentityContext context = newContext();

        assertThatThrownBy(() -> verwerk(context)).isInstanceOf(IdentityBrokerException.class);
    }

    @Test
    void weigertEenMapperZonderClaimnaamOfNotitienaam() {
        BrokeredIdentityContext context = loginMet("acr", "high");

        assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, mapperModel("note", "x"), context))
                .isInstanceOf(IdentityBrokerException.class)
                .hasMessageContaining("claim.name");
        assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, mapperModel("claim.name", "acr"), context))
                .isInstanceOf(IdentityBrokerException.class)
                .hasMessageContaining("note");
    }

    @Test
    void eenLatereLoginZonderDeClaimLaatDeWaardeVanEenEerdereLoginNietStaan() {
        verwerk(loginMet("acr", "high"));
        BrokeredIdentityContext tweede = loginMet(null, null);

        verwerk(tweede);

        assertThat(sessionNotes(tweede)).containsEntry("acr", "");
    }

    @Test
    void eersteLoginHoudtDeWaardeNaDeSerialisatieVanDeContextVast() {
        BrokeredIdentityContext context = loginMet("acr", "high");
        verwerk(context);
        context.getContextData().remove(OIDCIdentityProvider.VALIDATED_ID_TOKEN);

        mapper.importNewUser(null, null, null, model, context);
        assertThat(sessionNotes(context)).containsEntry("acr", "high");
        mapper.updateBrokeredUser(null, null, null, model, context);
        assertThat(sessionNotes(context)).containsEntry("acr", "high");
    }

    @Test
    void zetZonderTokenOpEenLaterHaakjeEenLegeNotitie() {
        BrokeredIdentityContext context = newContext();

        mapper.importNewUser(null, null, null, model, context);

        assertThat(sessionNotes(context)).containsEntry("acr", "");
    }

    @Test
    void isAlleenBedoeldVoorOidcKoppelingenEnDraaitInElkeSynchronisatiemodus() {
        assertThat(mapper.getCompatibleProviders()).containsExactly("oidc");
        assertThat(mapper.supportsSyncMode(IdentityProviderSyncMode.LEGACY)).isTrue();
        assertThat(mapper.getId()).isEqualTo("nlportal-oidc-claim-note-mapper");
        assertThat(mapper.getConfigProperties()).extracting("name").contains("claim.name", "note");
        assertThat(mapper.getDisplayCategory()).isNotBlank();
        assertThat(mapper.getDisplayType()).isNotBlank();
        assertThat(mapper.getHelpText()).isNotBlank();
    }

    // --- BSN-kwalificatie (#550): bij een DigiD-broker via OIDC (Signicat) draagt nin_type het type van het nummer ---
    private static final String BSN = "999999990";
    private final IdentityProviderMapperModel metKwalificatie = mapperModel(
            "claim.name", "idp_id", "note", "acting_subject_id", "qualifier.claim", "nin_type", "qualifier.value", "BSN", "oin", "00000099000000000001");

    private static BrokeredIdentityContext bsnLogin(Object type) {
        JsonWebToken token = new JsonWebToken();
        token.issuer("https://idp.example/auth/open");
        token.setOtherClaims("idp_id", "s00000000:" + BSN);
        if (type != null) token.setOtherClaims("nin_type", type);
        BrokeredIdentityContext context = newContext();
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, token);
        return context;
    }

    @Test
    void neemtHetBsnOverBijDeVereisteKwalificatie() {
        BrokeredIdentityContext context = bsnLogin("BSN");

        mapper.preprocessFederatedIdentity(null, null, metKwalificatie, context);

        assertThat(sessionNotes(context)).containsEntry("acting_subject_id", "s00000000:" + BSN);
    }

    @Test
    void weigertEenAfwijkendeOfOntbrekendeKwalificatieZonderDeWaardeTeNoemen() {
        for (Object type : new Object[] {"SSN", "bsn", "", " BSN", null, List.of("BSN"), 1}) {
            BrokeredIdentityContext context = bsnLogin(type);

            assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, metKwalificatie, context))
                    .as("kwalificatie %s", type)
                    .isInstanceOf(IdentityBrokerException.class)
                    .hasMessageContaining("kwalificatie")
                    .hasMessageNotContaining(BSN);
            assertThat(sessionNotes(context)).isEmpty();
        }
    }

    @Test
    void toetstGeenKwalificatieAlsDeClaimzelfOntbreektWantDanIsErGeenBsn() {
        BrokeredIdentityContext context = loginMet(null, null);

        mapper.preprocessFederatedIdentity(null, null, metKwalificatie, context);

        assertThat(sessionNotes(context)).containsEntry("acting_subject_id", "");
    }

    @Test
    void eenKwalificatieclaimZonderVereisteWaardeIsEenConfiguratiefoutEnFaaltGesloten() {
        IdentityProviderMapperModel zonderWaarde =
                mapperModel("claim.name", "idp_id", "note", "acting_subject_id", "qualifier.claim", "nin_type");

        assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, zonderWaarde, bsnLogin("BSN")))
                .isInstanceOf(IdentityBrokerException.class)
                .hasMessageContaining("qualifier.value");
    }

    @Test
    void alleenDeExacteWaardeUitZetDeToetsUit() {
        IdentityProviderMapperModel uit = mapperModel(
                "claim.name", "idp_id", "note", "acting_subject_id", "qualifier.claim", "nin_type", "qualifier.value", "BSN", "qualifier.toets", "uit");
        BrokeredIdentityContext zonderType = bsnLogin(null);
        mapper.preprocessFederatedIdentity(null, null, uit, zonderType);
        assertThat(sessionNotes(zonderType)).containsEntry("acting_subject_id", "s00000000:" + BSN);

        for (String waarde : new String[] {"aan", "UIT", "false", "", " uit"}) {
            IdentityProviderMapperModel aan = mapperModel(
                    "claim.name", "idp_id", "note", "acting_subject_id", "qualifier.claim", "nin_type", "qualifier.value", "BSN", "qualifier.toets", waarde);
            assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, aan, bsnLogin("SSN")))
                    .as("toets %s", waarde)
                    .isInstanceOf(IdentityBrokerException.class);
        }
    }

    @Test
    void legtEenWeigeringVastAlsBeveiligingseventMetOinEnActorZonderBsn() {
        java.util.List<String> regels = new java.util.ArrayList<>();
        java.util.logging.Logger logger = java.util.logging.Logger.getLogger("nl.nlportal.keycloak.beveiliging");
        java.util.logging.Handler handler =
                new java.util.logging.Handler() {
                    @Override
                    public void publish(java.util.logging.LogRecord record) {
                        regels.add(new java.util.logging.SimpleFormatter().formatMessage(record));
                    }

                    @Override
                    public void flush() {}

                    @Override
                    public void close() {}
                };
        logger.addHandler(handler);
        try {
            assertThatThrownBy(() -> mapper.preprocessFederatedIdentity(null, null, metKwalificatie, bsnLogin("SSN")))
                    .isInstanceOf(IdentityBrokerException.class);
        } finally {
            logger.removeHandler(handler);
        }

        assertThat(regels).singleElement().satisfies(regel -> {
            assertThat(regel)
                    .contains("type=login_geweigerd", "reden=bsn_kwalificatie", "oin=00000099000000000001", "actor=https://idp.example/auth/open");
            assertThat(regel).doesNotContain(BSN, "s00000000", "SSN");
        });
    }

    @Test
    void geeftDeKwalificatieinstellingenDoorAanDeBeheerder() {
        assertThat(mapper.getConfigProperties())
                .extracting("name")
                .containsExactly("claim.name", "qualifier.claim", "qualifier.value", "qualifier.toets", "oin", "note");
    }
}
