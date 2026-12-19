/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
import { DEFAULT_LOCALES } from "../default-locales";
import { Messages } from "../../interfaces/messages";

export const NL_NL_MESSAGES: Messages = {
  [DEFAULT_LOCALES.DUTCH]: {
    "app.appName": "NL Portal",
    "locales.en-GB": "English",
    "locales.nl-NL": "Nederlands",
    "pageTitles.overview": "Overzicht",
    "pageTitles.cases": "Mijn zaken",
    "pageTitles.messages": "Mijn berichten",
    "pageTitles.products": "Mijn producten",
    "pageTitles.documents": "Documenten",
    "pageTitles.offline": "Geen internetverbinding",
    "pageTitles.form": "Formulier",
    "pageTitles.account": "Mijn gegevens",
    "pageTitles.forms": "Formulieren",
    "pageTitles.tasks": "Mijn taken",
    "pageTitles.task": "Taak",
    "pageTitles.editContactInfo": "Contactgegevens",
    "pageTitles.editNotifications": "Meldingen",
    "pageTitles.belastingzaken": "Belastingzaken",
    "pageTitles.parkeren": "Parkeren",
    "pageTitles.inkomensondersteuning": "Inkomensondersteuning",
    "backlink.back": "Terug",
    "layout.skip": "Ga naar de inhoud",
    "header.logout": "Uitloggen",
    "header.welcome": "Welkom",
    "header.proxyFor": "Gemachtigd voor",
    "header.menuButton": "Menu",
    "menu.welcome": "Welkom",
    "menu.logout": "Uitloggen",
    "menu.menu-open-button": "Menu",
    "menu.menu-close-button": "Sluiten",
    "module.unavailable": "Tijdelijk niet beschikbaar",
    "module.unavailable.text":
      "Dit onderdeel is tijdelijk niet beschikbaar. Probeer het later opnieuw.",
    "section.error": "Dit onderdeel kan niet worden getoond.",
    "fout.module-niet-beschikbaar": "Dit onderdeel hoort niet bij uw gemeente.",
    "fout.koppelingsfout":
      "Het bronsysteem is tijdelijk niet bereikbaar. Probeer het later opnieuw.",
    "fout.sessie-verlopen":
      "Uw sessie is verlopen. Log opnieuw in om verder te gaan.",
    "fout.geen-toegang":
      "U heeft geen toegang tot deze gegevens of dit document.",
    "fout.bestand-verdacht":
      "Dit bestand kan niet worden verwerkt omdat onze antivirusscanner het als verdacht signaleert. Probeer een ander bestand.",
    "fout.bestand-te-groot":
      "Dit bestand is te groot. Kies een kleiner bestand.",
    "fout.bestandstype-niet-toegestaan":
      "Dit type bestand kan niet worden geüpload. Kies een ander bestandstype.",
    "fout.bestand-niet-controleerbaar":
      "Het bestand kan nu niet worden gecontroleerd. Probeer het later opnieuw.",
    "fout.onverwacht": "Er ging iets niet goed, probeer het later opnieuw.",
    "fout.referentie": "Noem bij contact met de gemeente dit referentienummer:",
    "fout.onvolledig": "De gegevens hieronder kunnen onvolledig zijn.",
    "onvolledig.title": "Uw overzicht is mogelijk niet volledig",
    "onvolledig.text.een":
      "Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de gegevens uit {bron} nu niet ophalen. Probeer het later opnieuw.",
    "onvolledig.text.meer":
      "Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de gegevens uit {bronnen} nu niet ophalen. Probeer het later opnieuw.",
    "onvolledig.text.afgekapt":
      "Wat u hieronder ziet klopt, maar het is niet de volledige lijst: er zijn meer gegevens dan we hier kunnen tonen. Neem contact op met de gemeente als u iets mist.",
    "onvolledig.opnieuw": "Opnieuw proberen",
    "onvolledig.referentienummer": "Referentienummer: {referentienummer}",
    "zaken.onvolledig.title": "Uw overzicht is mogelijk niet volledig",
    "zaken.onvolledig.text.een":
      "Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit het {bron} nu niet ophalen. Probeer het later opnieuw.",
    "zaken.onvolledig.text.meer":
      "Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit {bronnen} nu niet ophalen. Probeer het later opnieuw.",
    "zaken.onvolledig.text.afgekapt":
      "Wat u hieronder ziet klopt, maar het is niet de volledige lijst: er zijn mogelijk meer zaken dan we hier kunnen tonen. Neem contact op met de gemeente als u een zaak mist.",
    "zaken.opnieuw": "Opnieuw proberen",
    "zaken.fout.referentienummer": "Referentienummer: {referentienummer}",
    "menu.authorized-login-label": "Ingelogd namens",
    "breadcrumb.overview": "Overzicht",
    "breadcrumb.cases": "Mijn zaken",
    "breadcrumb.cases.details": "Details",
    "breadcrumb.tasks": "Mijn taken",
    "breadcrumb.tasks.details": "Details",
    "breadcrumb.messages": "Mijn berichten",
    "breadcrumb.messages.details": "Details",
    "breadcrumb.products": "Mijn producten",
    "breadcrumb.products.details": "Details",
    "breadcrumb.account": "Mijn gegevens",
    "breadcrumb.account.editContactInfo": "Contactgegevens",
    "breadcrumb.account.editNotifications": "Meldingen",
    "breadcrumb.oidc": "OIDC",
    "breadcrumb.belastingzaken": "Belastingzaken",
    "breadcrumb.belastingzaken.details": "Details",
    "breadcrumb.parkeren": "Parkeren",
    "breadcrumb.parkeren.details": "Details",
    "breadcrumb.inkomensondersteuning": "Inkomensondersteuning",
    "breadcrumb.inkomensondersteuning.details": "Details",
    "breadcrumb.noMatch": "Pagina niet gevonden",
    "language-switcher.title": "Kies uw voorkeurstaal",
    "language-switcher.shortname.en-GB": "EN",
    "language-switcher.shortname.nl-NL": "NL",
    "language-switcher.fullname.en-GB": "English",
    "language-switcher.fullname.nl-NL": "Nederlands",
    "modal.close": "Sluiten",
    "titles.currentCases": "Lopende zaken",
    "titles.completedCases": "Afgeronde zaken",
    "frontendConfigError.title": "Het portaal kan nu niet worden geladen",
    "frontendConfigError.description":
      "We konden de instellingen van het portaal niet ophalen. Dit komt meestal door een tijdelijke storing. Probeer het opnieuw, of kom later terug.",
    "frontendConfigError.retry": "Opnieuw proberen",
    "unexpectedError.title": "Er ging iets mis",
    "unexpectedError.description":
      "<p>We kunnen deze pagina op dit moment niet tonen. Probeer de pagina opnieuw te laden of ga naar de <link>overzichtspagina</link>.</p><p>Blijft het probleem bestaan? Probeer het later opnieuw.</p>",
    "noMatchPage.title": "Pagina niet gevonden",
    "noMatchPage.text":
      "De pagina die u zocht kon niet worden gevonden. Het is mogelijk verwijderd, hernoemd of bestond niet. U kunt informatie zoeken via de zoekfunctie bovenin of via de homepage. <link>Ga naar het overzicht.</link>",
    "noMatchPage.contact.title": "Contact met de redactie",
    "noMatchPage.contact.text":
      "Bent u van mening dat de informatie niet op de website staat, maar dat dat wel zou moeten? Stuur dan een <link>bericht aan de gemeente.</link>",
    "noMatchPage.contact.href": "https://www.google.com",
    "overview.defaultFormTitle": "Bezwaar maken",
    "overview.showAllCases": "Bekijk alle zaken",
    "overview.currentCases": "Mijn lopende zaken",
    "tasksList.title": "Mijn taken",
    "casesList.title": "Mijn zaken",
    "casesList.viewAll": "Bekijk alle zaken ({total})",
    "casesList.viewAllZonderAantal": "Bekijk alle zaken",
    "casesList.empty": "Er zijn geen zaken.",
    "casesList.noClosedCases": "Er zijn geen zaken.",
    "casesList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "productsList.title": "Mijn producten",
    "productsList.viewAll": "Bekijk alle producten ({total})",
    "productsList.empty": "Er zijn geen producten.",
    "productsList.noClosedCases": "Er zijn geen producten.",
    "productsList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "caseDetails.resultAlert.verwerkt": "De aanvraag is behandeld",
    "caseDetails.resultAlert.toegekend": "De aanvraag is goedgekeurd",
    "caseDetails.resultAlert.verleend": "De aanvraag is goedgekeurd",
    "caseDetails.resultAlert.afgehandeld": "De aanvraag is klaar",
    "caseDetails.resultAlert.verstrekt": "De aanvraag is goedgekeurd",
    "caseDetails.resultAlert.afgewezen": "De aanvraag is niet goedgekeurd",
    "caseDetails.resultAlert.geweigerd": "De aanvraag is geweigerd",
    "caseDetails.resultAlert.afgebroken": "De aanvraag is gestopt",
    "caseDetails.resultAlert.ingetrokken": "De aanvraag is teruggenomen",
    "caseDetails.caseNumber": "Zaaknummer",
    "caseDetails.bron": "Afkomstig uit",
    "caseDetails.description": "Omschrijving",
    "caseDetails.resultaat": "Resultaat",
    "caseDetails.resultaatToelichting": "Toelichting resultaat",
    "caseDetails.creationDate": "Aanvraagdatum",
    "caseDetails.status": "status",
    "caseDetails.documents": "documenten",
    "caseDetails.statusHeader": "Status",
    "caseDetails.substatussenOnvolledig":
      "De tussenstappen van de status zijn nu niet op te halen en kunnen onvolledig zijn.",
    "caseDetails.detailsHeader": "Details",
    "caseDetails.contactHeader": "Eerdere contactmomenten",
    "caseDetails.contactError":
      "De contactmomenten konden niet worden opgehaald.",
    "caseDetails.documentsHeader": "Documenten",
    "caseDetails.showAllDocuments": "Toon alle documenten",
    "caseDetails.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "caseDetails.statusUnknown": "niet beschikbaar",
    "caseDetails.contacttimeline.today": "vandaag",
    "caseDetails.contacttimeline.yesterday": "gisteren",
    "decisionsList.title": "Wat kan ik regelen",
    "messageDetails.sent": "Bericht verstuurd op {date} om {time}",
    "documents.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "offline.warning":
      "Maak verbinding met het internet om gebruik te maken van {applicationName}.",
    "element.loading": "Aan het laden",
    "element.download": "Download",
    "account.leadParagraph":
      "Op deze pagina ziet u uw persoonlijke gegevens en hoe wij die gebruiken om contact met u te houden.",
    "account.contactHeader": "Contact",
    "account.notificationsHeader": "Meldingen en updates",
    "account.detailsHeader": "Persoonsgegevens",
    "account.addressHeader": "Adres",
    "account.companyInfoHeader": "Bedrijfsgegevens",
    "account.BusinessAddressHeader": "Vestigingsadres",
    "account.inhabitantAmountHeader": "Aantal inwoners adres",
    "account.inhabitantAmountDescription":
      "Staat er een ander aantal inwoners op uw address ingeschreven dan u verwacht? Dan kunt u een adresonderzoek aanvragen bij de gemeente. U kunt een adresonderzoek ook intrekken",
    "account.edit": "Wijzig",
    "account.cancel": "Annuleren",
    "account.save": "Opslaan",
    "account.detail.contact": "Contactgegevens",
    "account.detail.contact.description":
      "Hier vindt u uw e-mailadres en telefoonnummer waarmee we u kunnen bereiken.",
    "account.detail.meldingen": "Meldingen",
    "account.detail.meldingen.description":
      "Stel in waarvoor u meldingen wilt ontvangen en op welke manier.",
    "account.detail.persoonsgegevens": "Persoonsgegevens",
    "account.detail.persoonsgegevens.description":
      "Dit zijn uw persoonsgegevens zoals naam, bsn, etc.",
    "account.detail.adres": "Adresgegevens",
    "account.detail.adres.description":
      "Dit zijn uw adresgegevens; u kunt hier ook een verhuizing doorgeven.",
    "account.detail.emailadres": "E-mailadres",
    "account.detail.emailadres.error": "voer een geldig e-mailadres in",
    "account.detail.telefoonnummer": "Telefoonnummer",
    "account.detail.telefoonnummer.error": "Dit is geen geldig nummer",
    "account.detail.telefoonnummer.error.invalidChars":
      "Gebruik alleen 0-9 en eventueel een '+'",
    "account.detail.validation.success.title":
      "Gelukt. U heeft uw wijziging doorgegeven.",
    "validationForm.description":
      "Wij hebben u een code gestuurd op {email}. Voer de code hieronder in om uw nieuwe e-mailadres te bevestigen. Let op! De code kan in uw spambox terecht zijn gekomen.",
    "validationForm.label": "Verificatiecode",
    "validationForm.labelDescription": "De code verloopt over {time}",
    "validationForm.error": "Vul de verificatiecode in.",
    "validationForm.cancel": "Code opnieuw verzenden",
    "validationForm.timeError.Title": "Verificatiecode verlopen",
    "validationForm.timeError.Text":
      "De verificatiecode is verlopen. Vraag een nieuwe code aan om verder te gaan.",
    "validationForm.validationError.Title": "Verificatiecode ongeldig",
    "validationForm.validationError.Text":
      "De verificatiecode is ongeldig. Vraag een nieuwe code aan om verder te gaan.",
    "account.detail.aanmaakkanaal": "E-mailmeldingen",
    "account.detail.aanmaakkanaal.description":
      "Staat je keuze op nee? Dan kunt u toch nog e-mails ontvangen. Dit komt omdat nog niet alle systemen van de gemeente zijn aangesloten op het klantportaal.",
    "account.detail.aanmaakkanaal.true": "Ja",
    "account.detail.aanmaakkanaal.false": "Nee",
    "account.detail.firstNames": "Voornamen",
    "account.detail.lastName": "Achternaam",
    "account.detail.gender": "Geslacht",
    "account.detail.citizenServiceNumber": "Burgerservicenummer",
    "account.detail.dateOfBirth": "Geboortedatum",
    "account.detail.countryOfBirth": "Geboorteland",
    "account.detail.nationality": "Nationaliteit",
    "account.detail.confidentialityOfPersonalData":
      "Geheimhouding persoonsgegevens",
    "account.detail.confidentialityOfPersonalData.true": "Ja",
    "account.detail.confidentialityOfPersonalData.false": "Nee",
    "account.detail.street": "Straat",
    "account.detail.postalCodeAndCity": "Postcode en plaats",
    "account.detail.aanvangsDatum": "Aanvangsdatum",
    "account.detail.inhabitantAmount": "Aantal inwoners op uw woonadres",
    "account.detail.kvkNumber": "KVK-nummer",
    "account.detail.companyName": "Naam bedrijf",
    "account.detail.legalForm": "Rechtsvorm",
    "account.detail.emailadres.modal.toevoegen": "Emailadres toevoegen",
    "account.detail.emailadres.modal.cancel": "Annuleren",
    "account.detail.emailadres.modal.confirm": "Opslaan",
    "account.detail.emailadres.modal.text":
      "Zodat wij u meldingen per email kunnen sturen.",
    "account.detail.telefoonnummer.modal.toevoegen": "Telefoonnummer toevoegen",
    "account.detail.telefoonnummer.modal.cancel": "Annuleren",
    "account.detail.telefoonnummer.modal.confirm": "Opslaan",
    "account.detail.telefoonnummer.modal.text":
      "Zodat wij u meldingen per telefoon kunnen sturen.",
    "account.detail.notification.form.post.title": "Post",
    "account.detail.notification.form.post.label": "Meldingen over uw zaken",
    "account.detail.notification.form.post.true":
      "U ontvangt altijd fysieke post als er een besluit is genomen.",
    "account.detail.notification.form.post.description":
      "U ontvangt altijd fysieke post als er een besluit is genomen.",
    "account.detail.notification.form.email.title": "Email",
    "account.detail.notification.form.email.label": "Meldingen over uw zaken",
    "account.detail.notification.form.email.true":
      "U ontvangt altijd een ontvangstbevestiging, besluit en taak per email.",
    "account.detail.notification.form.email.false":
      "U ontvangt <strong>géén</strong> ontvangstbevestiging, besluit en taak per email.",
    "account.detail.notification.form.email.description":
      "U ontvangt altijd een ontvangstbevestiging, besluit en taak per email.",
    "account.detail.notification.form.email.fieldvalue":
      "Ontvang statuswijzigingen per email",
    "account.detail.notification.form.save": "Wijzigingen opslaan",
    "account.detail.contactform.email": "Emailadres",
    "account.detail.contactform.telefoonnummer": "Telefoonnummer",
    "account.adres.links.addressResearchRequest": "Vraag onderzoek aan",
    "account.persoonsgegevens.links.changeInUseOfSurname":
      "Verandering naamgebruik aanvragen",
    "account.adres.links.changeRegisteredGender":
      "Vermelding geslacht wijzigen",
    "account.adres.links.reportChangeOfAddress": "Verhuizing doorgeven",
    "account.detail.wijzigingenBrp": "Wijzigingen en aanvragen BRP",
    "account.wijzigingEnAanvragenBRP.links.addressResearchMoreInfo":
      "Adresonderzoek aanvragen",
    "account.wijzigingEnAanvragenBRP.links.requestForChangeBrpInfo":
      "Persoonsgegevens BRP aanpassen",
    "account.wijzigingEnAanvragenBRP.links.requestConfidentialityOfDataInfo":
      "Geheimhouding persoonsgegevens aanvragen of intrekken",
    "account.pageIndex.title": "Op deze pagina",
    "forms.listSubHeader": "Beschikbare formulieren",
    "tasksList.viewAll": "Bekijk alle taken",
    "tasksList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "tasksList.empty": "Er zijn geen openstaande taken.",
    "task.portaalformulier.button": "Informatie geven",
    "task.ogonebetaling.button": "Betalen",
    "task.ogonebetaling.niet-beschikbaar":
      "Betalen is op dit moment niet beschikbaar.",
    "task.url.button": "Naar de taak",
    "task.url.nieuwVenster": "(opent in een nieuw venster)",
    "task.fetchError": "Er ging iets niet goed, probeer het later opnieuw.",
    "task.completeTitle": "Taak is afgerond",
    "task.completeDescription": "De taak is succesvol voltooid.",
    "task.paymentFailureText":
      "De betaling is helaas niet gelukt. Probeer het later nog een keer.",
    "task.paymentFailureTitle": "Betaling mislukt",
    "task.paymentSuccessText":
      "U ontvangt zo snel mogelijk een bevestigingsmail.",
    "task.paymentSuccessTitle": "Gelukt, u heeft betaald.",
    "taskDetails.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "taskDetails.errorTitle": "Het formulier kan niet worden geopend",
    "taskDetails.errorDescription":
      "De gegevens van deze taak konden niet worden ingelezen. Probeer het later opnieuw.",
    "taskDetails.completeTitle": "Taak is afgerond",
    "taskDetails.completeDescription": "De taak is succesvol voltooid.",
    "overviewpage.title": "Welkom",
    "overview.subTitle": "Gemachtigd voor",
    "overviewpage.paragraph":
      "In de NL-portal  kunt u zelf uw persoonlijke zaken regelen wanneer het u uitkomt. U kunt bijvoorbeeld uw rekeningen betalen en zien wanneer uw aanvraag klaar is.",
    "overviewpage.casesTitle": "Mijn zaken",
    "overviewpage.noEmail.title": "Geen e-mailadres",
    "overviewpage.noEmail.text":
      "Vul uw e-mailadres in. De gemeente kan u dan belangrijke meldingen sturen. Bijvoorbeeld over uw aanvraag of andere lopende zaken.",
    "overviewpage.noEmail.text.button": "E-mailadres invullen",
    "overviewpage.noEmailVerified.title": "Bevestig uw e-mailadres",
    "overviewpage.noEmailVerified.text":
      "Uw e-mailadres is nog niet bevestigd. Dit is nodig om contact met u op te kunnen nemen.",
    "overviewpage.noEmailVerified.text.button": "E-mailadres bevestigen",
    "actionLabels.today": "vandaag",
    "actionLabels.yesterday": "gisteren",
    "actionLabels.before": "vóór",
    "actionLabels.approachingDeadlineDay": "nog {days} dag",
    "actionLabels.approachingDeadlineDays": "nog {days} dagen",
    "tableList.viewAll": "Bekijk alle items ({total})",
    "tableList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "tableList.empty": "Er zijn geen onderdelen beschikbaar.",
    "tableList.link": "Bekijken",
    "actionList.title": "Wat kan ik regelen",
    "linkList.title": "Zie ook",
    "documentsList.title": "Documenten",
    "documentsList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "documentsList.empty": "Er zijn geen documenten beschikbaar.",
    "descriptionList.title": "Details",
    "descriptionList.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "descriptionList.empty": "Er zijn geen details beschikbaar.",
    "messagesList.fetchError": "Er is een fout opgetreden.",
    "messagesList.empty": "Er zijn geen berichten.",
    "messagesList.subject": "Onderwerp",
    "messagesList.date": "Datum bericht",
    "messagesList.new": "Nieuw",
    "messageContent.fetchError":
      "Er ging iets niet goed, probeer het later opnieuw.",
    "searchForm.tasks.searchLabel": "Zoek naar een taak",
    "searchForm.tasks.searchButton": "Zoeken",
    "searchForm.tasks.totalElements": "{total} taken",
    "searchForm.tasks.totalElements.singular": "{total} taak",
    "searchForm.cases.searchLabel": "Zoek naar een zaak",
    "searchForm.cases.searchButton": "Zoeken",
    "searchForm.cases.totalElements": "{total} zaken",
    "searchForm.cases.totalElements.singular": "{total} zaak",
    "searchForm.messages.searchLabel": "Zoek naar een bericht",
    "searchForm.messages.searchButton": "Zoeken",
    "searchForm.messages.totalElements": "{total} berichten",
    "searchForm.messages.totalElements.singular": "{total} bericht",
    "auth.inactive.title": "Wilt u ingelogd blijven?",
    "auth.inactive.text":
      "U heeft 10 minuten niets gedaan. U wordt binnenkort automatisch uitgelogd uit de beveiligde omgeving. Als u gegevens heeft ingevuld, dan gaan deze verloren. Klik op 'Ingelogd blijven' om verder te gaan of op 'Uitloggen' om te stoppen.",
    "auth.inactive.close": "Sluiten",
    "auth.inactive.logout": "Uitloggen",
    "auth.inactive.stayLoggedIn": "Ingelogd blijven",
    "auth.login.title": "Inloggen",
    "auth.login.intro":
      "Log in om uw zaken en gegevens bij uw gemeente makkelijk, snel en veilig te regelen.",
    "auth.login.gebruikersnaam": "Inloggen met gebruikersnaam en wachtwoord",
    "auth.login.knop": "Inloggen",
    "auth.login.gemachtigd.vraag": "Bent u gemachtigd?",
    "auth.login.digid.geen": "Geen DigiD?",
    "auth.login.digid.aanvragen": "Vraag DigiD aan",
    "auth.login.ondertitel.digid": "Laat zien wie u bent",
    "auth.login.mislukt": "Inloggen is niet gelukt. Probeer het opnieuw.",
    "auth.login.geannuleerd":
      "U heeft het inloggen geannuleerd. Wilt u inloggen, kies dan hieronder een inlogmiddel.",
    "auth.login.digid.gemachtigde": "Log in plaats hiervan in als gemachtigde.",
    "auth.login.verlopen":
      "Uw sessie is verlopen. Log opnieuw in om verder te gaan.",
    "auth.login.fout":
      "We kunnen nu niet nagaan of u bent ingelogd. Probeer het later opnieuw.",
    "auth.login.ondertitel.yivi": "Log in met de Yivi-app op uw telefoon.",
    "auth.login.ondertitel.eherkenning": "Log in namens uw bedrijf.",
    "auth.login.kaart.digid": "Inloggen met DigiD",
    "auth.login.kaart.yivi": "Inloggen met Yivi",
    "auth.login.kaart.eherkenning": "Inloggen met eHerkenning",
    "form.submit": "Verstuur",
    "form.cancel": "Annuleren",
    "form.success.title": "Gelukt",
    "form.success.text": "Uw aanvraag is succesvol verwerkt.",
    "form.error.title": "Er is iets misgegaan",
    "form.error.text": "Probeer het later opnieuw.",
    "quickLinks.title": "Snel naar",
    "footer.legal.privacy": "Privacy",
    "footer.legal.voorwaarden": "Voorwaarden",
    "footer.legal.proclaimer": "Proclaimer",
    "footer.legal.toegankelijkheid": "Toegankelijkheid",
    "footer.legal.cookies": "Cookies",
    "footer.legal.vacatures": "Vacatures",
    "footer.legal.pers": "Pers",
    "footer.contact.title": "Contact",
    "footer.contact.telefoon": "Bel ons",
    "footer.contact.formulier": "Stel een vraag",
    "footer.contact.buttonlabel": "Contactpagina",
    "formio.fileUpload.error":
      "Er is een fout opgetreden tijdens het uploaden van het bestand.",
    "formio.fileUpload.text": "Sleep uw bestand hier of",
    "formio.fileUpload.buttonLabel": "Kies een bestand",
    "pageTitles.afval": "Mijn afval",
    "breadcrumb.afval": "Mijn afval",
    "afval.title": "Mijn afval",
    "afval.subtitle":
      "Bekijk hoeveel afval je hebt aangeboden op jouw woonadres.",
    "afval.jaar.label": "Belastingjaar",
    "afval.adres.title": "Jouw woonadres",
    "afval.adres.woonadres": "Woonadres",
    "afval.adres.inschrijfdatum": "Ingeschreven sinds",
    "afval.adres.uitleg":
      "Wij laten alleen het afval van jouw eigen woonadres zien.",
    "afval.adres.toon": "Controleer jouw woonadres",
    "afval.adres.verberg": "Verberg jouw woonadres",
    "afval.periode.begint":
      "In {jaar} zie je gegevens vanaf {datum}. Dat is de dag dat je op dit adres bent gaan wonen.",
    "afval.periode.onvolledig":
      "De exacte inschrijfdatum op je woonadres is onbekend. Hierdoor worden mogelijk niet alle gegevens getoond. Klopt het niet? Neem dan <contact>contact op met de gemeente</contact>.",
    "afval.geleegd.title": "Wanneer is jouw afvalcontainer geleegd?",
    "afval.geleegd.datum": "Datum",
    "afval.geleegd.afvalsoort": "Afvalsoort",
    "afval.geleegd.kg": "Gewicht (kg)",
    "afval.geleegd.empty": "In {jaar} is jouw afvalcontainer niet geleegd.",
    "afval.geleegd.aantal": "{aantal} keer geleegd",
    "afval.stortingen.title": "Stortingen in verzamelcontainers",
    "afval.stortingen.datum": "Datum",
    "afval.stortingen.afvalsoort": "Afvalsoort",
    "afval.stortingen.container": "Container",
    "afval.stortingen.liters": "Liters",
    "afval.stortingen.empty":
      "Er zijn in {jaar} geen stortingen geregistreerd.",
    "afval.stortingen.aantal": "{aantal} stortingen",
    "afval.totaal.title": "Totaal per afvalsoort",
    "afval.totaal.afvalsoort": "Afvalsoort",
    "afval.totaal.eenheid": "Eenheid",
    "afval.totaal.totaal": "Totaal",
    "afval.eenheid.kg": "kg",
    "afval.eenheid.liter": "liter",
    "afval.laden": "Jouw afval wordt geladen",
    "afval.fout.AFVAL_GEEN_ADRES.title": "Er is geen woonadres gevonden",
    "afval.fout.AFVAL_GEEN_ADRES.text":
      "In de basisregistratie personen staat geen woonadres voor jou. Daarom kunnen wij jouw afval niet laten zien. Klopt dit niet?",
    "afval.fout.AFVAL_INSCHRIJFDATUM_ONTBREEKT.title":
      "Wij weten niet sinds wanneer je hier woont",
    "afval.fout.AFVAL_INSCHRIJFDATUM_ONTBREEKT.text":
      "Bij jouw woonadres staat geen datum van inschrijving. Zonder die datum laten wij geen afval zien, want het afval van vorige bewoners is niet van jou.",
    "afval.fout.AFVAL_ADRES_ONBEKEND.title":
      "Jouw woonadres is niet bekend bij de afvalregistratie",
    "afval.fout.AFVAL_ADRES_ONBEKEND.text":
      "De afvalregistratie van de gemeente kent jouw woonadres niet. Probeer het later nog eens. Blijft dit gebeuren?",
    "afval.fout.AFVAL_PERIODE_ONGELDIG.title":
      "Dit belastingjaar kunnen wij niet laten zien",
    "afval.fout.AFVAL_PERIODE_ONGELDIG.text":
      "Kies een ander belastingjaar. Het jaar dat je koos ligt voor jouw inschrijfdatum of in de toekomst.",
    "afval.fout.AFVAL_NIET_BIJ_MACHTIGING.title":
      "Je kunt het afval van een ander nog niet bekijken",
    "afval.fout.AFVAL_NIET_BIJ_MACHTIGING.text":
      "Namens een ander zie je hier nog geen afval. Kijk voor jezelf om jouw eigen afval te zien.",
    "afval.fout.AFVAL_ALLEEN_VOOR_BURGER.title":
      "Mijn afval is er alleen voor burgers",
    "afval.fout.AFVAL_ALLEEN_VOOR_BURGER.text":
      "Je bent ingelogd namens een organisatie. Afvalgegevens zijn er alleen voor een burger, op het eigen woonadres.",
    "afval.fout.KOPPELING_FOUT.title":
      "Het ophalen van jouw afval is niet gelukt",
    "afval.fout.KOPPELING_FOUT.text":
      "Er ging iets mis bij de afvalregistratie. Probeer het later nog eens. Gaat het weer mis?",
    "afval.fout.KOPPELING_FOUT.referentienummer":
      "Referentienummer: {referentienummer}",
    "afval.fout.KOPPELING_FOUT.suffix": "en geef het referentienummer door.",
    "afval.fout.MODULE_UIT.title": "Mijn afval is tijdelijk niet beschikbaar",
    "afval.fout.MODULE_UIT.text": "Probeer het later nog eens.",
    "afval.fout.contact": "Neem contact op met de gemeente",
    "afval.periode.title": "Je gegevens beginnen bij je inschrijving",
    "afval.periode.onvolledig.title": "Mogelijk niet alle gegevens",
    "toegankelijkheid.title": "Toegankelijkheid van de kleuren",
    "toegankelijkheid.bron": "Thema: {thema}. Gemeten op {datum}.",
    "toegankelijkheid.meten": "Bezig met meten…",
    "toegankelijkheid.uitkomst.title": "Uitkomst van de contrastcontrole",
    "toegankelijkheid.samenvatting.voldoet":
      "Alle gemeten kleurparen voldoen aan WCAG 2.2 niveau AA.",
    "toegankelijkheid.samenvatting.voldoetNiet":
      "Niet alle kleurparen voldoen aan WCAG 2.2 niveau AA. Deze pagina meldt dit alleen; het portaal blijft werken.",
    "toegankelijkheid.tabel.caption": "Gemeten contrast per kleurpaar",
    "toegankelijkheid.tabel.paar": "Kleurpaar",
    "toegankelijkheid.tabel.voorbeeld": "Voorbeeld en gemeten kleuren",
    "toegankelijkheid.voorbeeld.toelichting":
      "Per kleurpaar ziet u hoe het eruitziet met de gemeten kleuren, en staan de kleuren ook als hexcode genoteerd.",
    "toegankelijkheid.voorbeeld.tekst": "Voorbeeld",
    "toegankelijkheid.kleur.voorgrond": "Voorgrond",
    "toegankelijkheid.kleur.focusrand": "Focusrand",
    "toegankelijkheid.kleur.achtergrond": "Achtergrond",
    "toegankelijkheid.tabel.gemeten": "Gemeten ratio",
    "toegankelijkheid.tabel.vereist": "Vereist (AA)",
    "toegankelijkheid.tabel.aaa": "AAA-waarde",
    "toegankelijkheid.tabel.resultaat": "Resultaat",
    "toegankelijkheid.paar.tekst": "Tekst op de achtergrond",
    "toegankelijkheid.paar.link": "Link op de achtergrond",
    "toegankelijkheid.paar.knop": "Tekst op een knop",
    "toegankelijkheid.paar.footer": "Link in de footer",
    "toegankelijkheid.paar.focus": "Focusrand op de achtergrond",
    "toegankelijkheid.aaa.haalt": "gehaald",
    "toegankelijkheid.aaa.haaltNiet": "niet gehaald",
    "toegankelijkheid.resultaat.voldoet": "Voldoet",
    "toegankelijkheid.resultaat.voldoetNiet": "Voldoet niet",
    "toegankelijkheid.resultaat.onmeetbaar": "Niet te meten",
    "toegankelijkheid.methode.title": "Hoe is gemeten",
    "toegankelijkheid.methode.text":
      'De norm is WCAG 2.2 niveau AA: voldoende contrast voor gewone tekst is 4,5:1, voor grote tekst en onderdelen van de interface 3:1. De pagina leest in uw browser de berekende kleuren van een vaste lijst voorbeeldelementen (tekst, link, knop, footer en focusrand), inclusief wat via het thema of eigen CSS is ingesteld. De ratio is de relatieve-luminantieformule van WCAG en wordt afgekapt, niet afgerond. Een doorzichtige kleur wordt gemengd met de laag eronder, en wit geldt als daar niets staat. Heeft een laag een achtergrondafbeelding of verloop, dan staat het paar als "niet te meten". De focusrand wordt gemeten op een voorbeeldlink met de focusklasse van het design system, die dezelfde omtrek toepast als bij toetsenbordfocus. Heeft het thema daar geen zichtbare omtrek voor, dan staat het paar als "niet te meten". Andere componenten, zoals knoppen, kunnen hun focus anders tonen en worden niet apart gemeten. De meting gebeurt op voorbeeldelementen op deze pagina, niet op elk element van de portal.',
    "toegankelijkheid.grens.title": "Wat deze pagina niet dekt",
    "toegankelijkheid.grens.text":
      "Alleen het kleurcontrast van deze vijf kleurparen wordt gemeten. Achtergrondafbeeldingen en verlopen, hover- en actieve staten, andere pagina's en alle andere WCAG-eisen (zoals toetsenbordbediening, labels en structuur) vallen buiten deze controle.",
    "toegankelijkheid.grens.verklaring":
      "Deze pagina is geen toegankelijkheidsverklaring. Overheidsinstanties publiceren volgens het Besluit digitale toegankelijkheid overheid een eigen toegankelijkheidsverklaring: <link>bekijk de toegankelijkheidsverklaring van uw gemeente</link>.",
    "toegankelijkheid.nlds.title": "Kleuren en het NL Design System",
    "toegankelijkheid.nlds.text":
      "Het NL Design System legt kleuren vast in design tokens: benoemde waarden, zoals de kleur van een link, die elk onderdeel van de portal gebruikt. Een gemeente past de tokens van het thema aan en alle onderdelen volgen. Controleer daarna of de gekozen kleuren hier nog voldoen.",
  },
};
