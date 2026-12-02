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

import java.util.ArrayList;
import java.util.List;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.broker.provider.IdentityBrokerException;
import org.keycloak.dom.saml.v2.assertion.AssertionType;
import org.keycloak.dom.saml.v2.assertion.AttributeStatementType;
import org.keycloak.dom.saml.v2.assertion.AttributeType;
import org.keycloak.dom.saml.v2.assertion.NameIDType;
import org.jboss.logging.Logger;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.RealmModel;
import org.keycloak.provider.ProviderConfigProperty;

/**
 * zet een SAML-attribuut (bijvoorbeeld ActingSubjectID of LegalSubjectID) in een gebruikerssessie-notitie in plaats
 * van in een gebruikersattribuut. Ontbreekt het attribuut, dan zet de mapper een lege notitie. Het attribuut moet
 * precies een waarde hebben van een ondersteund type; anders faalt de login (liever geen login dan een gekozen
 * waarde), ook bij een attribuut zonder waarde. Een versleuteld attribuut (de naam zit in de versleuteling) laat de
 * login ook falen.
 *
 * <p>De toets is fail-closed: zonder instelling geldt {@code nameid.qualifier} = {@code urn:nl-eid-gdi:1.0:id:legacy-BSN}
 * (DigiD en Toegang); alleen {@code nameid.qualifier.toets=uit} zet hem uit. De waarde moet een NameID zijn met precies die {@code NameQualifier}: alleen dan is bekend dat de waarde een BSN is en geen
 * pseudoniem of sectoraal nummer van een andere sector. Een gewone tekstwaarde draagt geen kwalificatie en wordt dan
 * geweigerd. De weigering is een beveiligingsevent in de Keycloak-log (OIN van de gemeente, realm, koppeling en uitgever van de assertion,
 * nooit de waarde of de NameID, want die bevat het BSN) en laat de login falen.
 */
public class SamlAttributeToSessionNoteMapper extends SamlSessionNoteMapper {
    public static final String PROVIDER_ID = "nlportal-saml-attribute-note-mapper";
    public static final String ATTRIBUTE_NAME = "attribute.name";
    public static final String NAME_QUALIFIER = "nameid.qualifier";
    public static final String NAME_QUALIFIER_CHECK = "nameid.qualifier.toets";
    /** De enige waarde van {@link #NAME_QUALIFIER_CHECK} die de toets uitzet; elke andere waarde laat hem aan. */
    public static final String CHECK_OFF = "uit";
    public static final String BSN_NAME_QUALIFIER = "urn:nl-eid-gdi:1.0:id:legacy-BSN";
    public static final String OIN = "oin";
    private static final Logger SECURITY = Logger.getLogger("nl.nlportal.keycloak.beveiliging");

    @Override
    public String getDisplayType() {
        return "SAML Attribute to User Session Note";
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public String getHelpText() {
        return "Zet de waarde van een SAML-attribuut in een sessienotitie.";
    }

    @Override
    protected List<ProviderConfigProperty> sourceProperties() {
        return List.of(
                property(ATTRIBUTE_NAME, "Attribuutnaam", "Naam van het SAML-attribuut."),
                property(
                        NAME_QUALIFIER,
                        "Vereiste NameQualifier",
                        "Als ingesteld: de waarde moet een NameID zijn met precies deze NameQualifier (BSN: "
                                + "urn:nl-eid-gdi:1.0:id:legacy-BSN); anders faalt de login."),
                property(
                        NAME_QUALIFIER_CHECK,
                        "BSN-toets uitzetten",
                        "Alleen de waarde \"uit\" zet de NameQualifier-toets uit (alleen ontwikkeling, DigiD-simulator); anders "
                                + "is hij aan, ook als dit veld of de NameQualifier leeg is."),
                property(OIN, "OIN van de gemeente", "Voor het beveiligingsevent bij een geweigerde NameQualifier (geen geheim)."));
    }

    @Override
    protected String readValue(IdentityProviderMapperModel model, BrokeredIdentityContext context) {
        String wanted = required(model, ATTRIBUTE_NAME);
        String qualifier = qualifier(model);
        AssertionType assertion = assertion(context);
        if (assertion == null) return null;
        List<String> values = new ArrayList<>();
        for (AttributeStatementType statement : assertion.getAttributeStatements()) {
            for (AttributeStatementType.ASTChoiceType choice : statement.getAttributes()) {
                // De naam van een versleuteld attribuut zit in de versleuteling: het kan het gezochte zijn. Stil
                // overslaan zou een lege notitie geven terwijl de waarde er wel was; liever geen login.
                if (choice.getEncryptedAssertion() != null) {
                    throw new IdentityBrokerException(
                            "De assertion bevat een versleuteld attribuut; ontsleutelen wordt niet ondersteund");
                }
                AttributeType attribute = choice.getAttribute();
                if (attribute != null && wanted.equals(attribute.getName())) {
                    if (attribute.getAttributeValue().isEmpty()) {
                        throw new IdentityBrokerException("Attribuut " + wanted + " heeft geen waarde");
                    }
                    for (Object value : attribute.getAttributeValue()) values.add(text(wanted, value, qualifier));
                }
            }
        }
        if (values.size() > 1) {
            throw new IdentityBrokerException("Attribuut " + wanted + " heeft meer dan een waarde");
        }
        // Geen attribuut: expliciet leeg, niet weglaten (zie SessionNoteMapper).
        return values.isEmpty() ? "" : values.get(0);
    }

    // Fail-closed (#550): zonder instelling, of met een lege, geldt de BSN-kwalificatie. Alleen de exacte waarde "uit" zet de toets uit.
    private static String qualifier(IdentityProviderMapperModel model) {
        if (CHECK_OFF.equals(model.getConfig().get(NAME_QUALIFIER_CHECK))) return null;
        String qualifier = model.getConfig().get(NAME_QUALIFIER);
        return qualifier == null || qualifier.isBlank() ? BSN_NAME_QUALIFIER : qualifier;
    }

    // Alleen tekst of een NameID (BSN in de NameID zonder versleuteling); een EncryptedID of een ander type laat de login
    // falen. Met een vereiste NameQualifier is alleen een NameID met precies die kwalificatie een BSN.
    private static String text(String attribute, Object value, String qualifier) {
        String text = null;
        // De waarde zelf komt nooit in een foutmelding: dat is het BSN.
        if (qualifier != null && !(value instanceof NameIDType nameId && qualifier.equals(nameId.getNameQualifier()))) {
            throw new NameQualifierException(attribute);
        }
        if (value instanceof String s) text = s;
        else if (value instanceof NameIDType nameId) text = nameId.getValue();
        // Keycloak levert een onbekend kindelement in een AttributeValue (zoals een EncryptedID) als tekst van de
        // geserialiseerde XML; markup is geen waarde, waar in de tekst ook (geen denylist op het begin).
        if (text == null || text.isBlank() || text.indexOf('<') >= 0) {
            throw new IdentityBrokerException("Attribuut " + attribute + " heeft een lege of niet-ondersteunde waarde");
        }
        return text;
    }

    @Override
    protected void refused(
            RealmModel realm, IdentityProviderMapperModel model, BrokeredIdentityContext context, IdentityBrokerException cause) {
        if (!(cause instanceof NameQualifierException)) return;
        AssertionType assertion = assertion(context);
        String issuer = assertion == null || assertion.getIssuer() == null ? null : assertion.getIssuer().getValue();
        // Alleen vaste velden en veilige tekens: de issuer komt uit een externe assertion (logregelvervalsing).
        SECURITY.warnf(
                "beveiligingsevent type=login_geweigerd reden=name_qualifier oin=%s realm=%s koppeling=%s actor=%s attribuut=%s",
                clean(model.getConfig().get(OIN)),
                clean(realm == null ? null : realm.getName()),
                clean(context.getIdpConfig() == null ? null : context.getIdpConfig().getAlias()),
                clean(issuer),
                clean(model.getConfig().get(ATTRIBUTE_NAME)));
    }

    private static String clean(String value) {
        if (value == null) return "onbekend";
        return value.substring(0, Math.min(value.length(), 200)).replaceAll("[^A-Za-z0-9_.:/@|-]", "_");
    }

    /** De waarde draagt niet de vereiste NameQualifier; het bericht noemt de waarde bewust niet. */
    private static final class NameQualifierException extends IdentityBrokerException {
        private static final long serialVersionUID = 1L;

        NameQualifierException(String attribute) {
            super("Attribuut " + attribute + " heeft niet de vereiste NameQualifier (geen BSN); de login wordt geweigerd");
        }
    }
}
