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

export const EN_GB_MESSAGES: Messages = {
  [DEFAULT_LOCALES.ENGLISH]: {
    "app.appName": "NL Portal",
    "locales.en-GB": "English",
    "locales.nl-NL": "Nederlands",
    "pageTitles.overview": "Overview",
    "pageTitles.cases": "My procedures",
    "pageTitles.messages": "My messages",
    "pageTitles.products": "My products",
    "pageTitles.documents": "Documents",
    "pageTitles.offline": "No internet connection",
    "pageTitles.form": "Form",
    "pageTitles.account": "My details",
    "pageTitles.forms": "Forms",
    "pageTitles.tasks": "My action items",
    "pageTitles.task": "My action item",
    "pageTitles.editContactInfo": "Contact details",
    "pageTitles.editNotifications": "Edit notifications",
    "pageTitles.belastingzaken": "Tax matters",
    "pageTitles.parkeren": "Parking",
    "pageTitles.inkomensondersteuning": "Income support",
    "backlink.back": "Back",
    "layout.skip": "Go to content",
    "header.logout": "Log out",
    "header.welcome": "Welcome",
    "header.proxyFor": "Proxy for",
    "header.menuButton": "Menu",
    "menu.welcome": "Welcome",
    "menu.logout": "Logout",
    "menu.menu-open-button": "Menu",
    "menu.menu-close-button": "Close",
    "module.unavailable": "Temporarily unavailable",
    "module.unavailable.text":
      "This part is temporarily unavailable. Please try again later.",
    "section.error": "This part cannot be shown.",
    "fout.module-niet-beschikbaar":
      "This section is not part of your municipality.",
    "fout.koppelingsfout":
      "The source system is temporarily unavailable. Please try again later.",
    "fout.sessie-verlopen":
      "Your session has expired. Please log in again to continue.",
    "fout.geen-toegang":
      "You do not have access to this information or document.",
    "fout.bestand-verdacht":
      "This file cannot be processed because our antivirus scanner flags it as suspicious. Try another file.",
    "fout.bestand-te-groot": "This file is too large. Choose a smaller file.",
    "fout.bestandstype-niet-toegestaan":
      "This type of file cannot be uploaded. Choose another file type.",
    "fout.bestand-niet-controleerbaar":
      "The file cannot be checked right now. Try again later.",
    "fout.onverwacht": "Something went wrong, please try again later.",
    "fout.referentie":
      "Please mention this reference number when contacting the municipality:",
    "fout.onvolledig": "The information below may be incomplete.",
    "onvolledig.title": "Your overview may be incomplete",
    "onvolledig.text.een":
      "What you see below is correct, but it may not be complete. We could not retrieve the data from {bron} right now. Please try again later.",
    "onvolledig.text.meer":
      "What you see below is correct, but it may not be complete. We could not retrieve the data from {bronnen} right now. Please try again later.",
    "onvolledig.text.afgekapt":
      "What you see below is correct, but it is not the full list: there is more data than we can show here. Contact the municipality if you are missing something.",
    "onvolledig.opnieuw": "Try again",
    "onvolledig.referentienummer": "Reference number: {referentienummer}",
    "zaken.onvolledig.title": "Your overview may be incomplete",
    "zaken.onvolledig.text.een":
      "What you see below is correct, but it may not be complete. We could not retrieve the cases from the {bron} right now. Please try again later.",
    "zaken.onvolledig.text.meer":
      "What you see below is correct, but it may not be complete. We could not retrieve the cases from {bronnen} right now. Please try again later.",
    "zaken.onvolledig.text.afgekapt":
      "What you see below is correct, but it is not the full list: there may be more cases than we can show here. Contact the municipality if you are missing a case.",
    "zaken.opnieuw": "Try again",
    "zaken.fout.referentienummer": "Reference number: {referentienummer}",
    "menu.authorized-login-label": "Logged in on behalf of",
    "breadcrumb.overview": "Overview",
    "breadcrumb.cases": "My cases",
    "breadcrumb.cases.details": "Details",
    "breadcrumb.tasks": "My action items",
    "breadcrumb.tasks.details": "Details",
    "breadcrumb.messages": "My messages",
    "breadcrumb.messages.details": "Details",
    "breadcrumb.products": "My products",
    "breadcrumb.products.details": "Details",
    "breadcrumb.account": "My details",
    "breadcrumb.account.editContactInfo": "Contact details",
    "breadcrumb.account.editNotifications": "Notifications",
    "breadcrumb.oidc": "OIDC",
    "breadcrumb.belastingzaken": "Tax matters",
    "breadcrumb.belastingzaken.details": "Details",
    "breadcrumb.parkeren": "Parking",
    "breadcrumb.parkeren.details": "Details",
    "breadcrumb.inkomensondersteuning": "Income support",
    "breadcrumb.inkomensondersteuning.details": "Details",
    "breadcrumb.noMatch": "Page not found",
    "language-switcher.title": "Choose your preferred language",
    "language-switcher.shortname.en-GB": "EN",
    "language-switcher.shortname.nl-NL": "NL",
    "language-switcher.fullname.en-GB": "English",
    "language-switcher.fullname.nl-NL": "Nederlands",
    "modal.close": "Close",
    "titles.currentCases": "Current procedures",
    "titles.completedCases": "Completed procedures",
    "noMatchPage.title": "Page not found",
    "frontendConfigError.title": "The portal cannot be loaded right now",
    "frontendConfigError.description":
      "We could not retrieve the portal settings. This is usually a temporary problem. Please try again, or come back later.",
    "frontendConfigError.retry": "Try again",
    "unexpectedError.title": "Something went wrong",
    "unexpectedError.description":
      "<p>We cannot display this page right now. Try reloading the page or go to the <link>home page</link>.</p><p>If the problem persists, please try again later.</p>",
    "noMatchPage.text":
      "The page you were looking for could not be found. It may have been deleted, renamed, or did not exist. You can search for information via the search function at the top or via the homepage. <link>Go to the overview.</link>",
    "noMatchPage.contact.title": "Contact the editors",
    "noMatchPage.contact.text":
      "Do you believe that the information is not on the website, but that it should be? Then send a <link>message to the municipality.</link>",
    "noMatchPage.contact.href": "https://www.google.com",
    "overview.defaultFormTitle": "Lodge an objection",
    "overview.showAllCases": "View all procedures",
    "overview.currentCases": "My current procedures",
    "tasksList.title": "My action items",
    "casesList.title": "My procedures",
    "casesList.viewAll": "View all procedures ({total})",
    "casesList.viewAllZonderAantal": "View all procedures",
    "casesList.empty": "There are no procedures.",
    "casesList.noClosedCases": "There are no procedures.",
    "casesList.fetchError": "Something went wrong, please try again later.",
    "productsList.title": "My products",
    "productsList.viewAll": "View all products ({total})",
    "productsList.empty": "There are no products.",
    "productsList.noClosedCases": "There are no products.",
    "productsList.fetchError": "Something went wrong, please try again later.",
    "caseDetails.resultAlert.verwerkt": "The application has been processed",
    "caseDetails.resultAlert.toegekend": "The application has been approved",
    "caseDetails.resultAlert.verleend": "The application has been approved",
    "caseDetails.resultAlert.afgehandeld": "The application has been ready",
    "caseDetails.resultAlert.verstrekt": "The application has been approved",
    "caseDetails.resultAlert.afgewezen":
      "The application has not been approved",
    "caseDetails.resultAlert.geweigerd": "The application has been rejected",
    "caseDetails.resultAlert.afgebroken": "The application has been stopped",
    "caseDetails.resultAlert.ingetrokken": "The application has been withdrawn",
    "caseDetails.caseNumber": "Procedure number",
    "caseDetails.bron": "Obtained from",
    "caseDetails.description": "Description",
    "caseDetails.resultaat": "Result",
    "caseDetails.resultaatToelichting": "Result explanation",
    "caseDetails.creationDate": "Application date",
    "caseDetails.status": "status",
    "caseDetails.documents": "documents",
    "caseDetails.statusHeader": "Status",
    "caseDetails.substatussenOnvolledig":
      "The intermediate steps of the status cannot be retrieved right now and may be incomplete.",
    "caseDetails.detailsHeader": "Details",
    "caseDetails.contactHeader": "Previous contact moments",
    "caseDetails.contactError": "The contact moments could not be retrieved.",
    "caseDetails.documentsHeader": "Documents",
    "caseDetails.showAllDocuments": "Show all documents",
    "caseDetails.fetchError": "Something went wrong, please try again later.",
    "caseDetails.statusUnknown": "not available",
    "caseDetails.contacttimeline.today": "today",
    "caseDetails.contacttimeline.yesterday": "yesterday",
    "messageDetails.sent": "Message sent on {date} at {time}",
    "decisionsList.title": "What can I arrange",
    "documents.fetchError": "Something went wrong, please try again later.",
    "offline.warning":
      "In order to use {applicationName}, an internet connection is required.",
    "element.loading": "Loading",
    "element.download": "Download",
    "account.leadParagraph":
      "On this page, you can see your personal information and how we use it to stay in touch with you.",
    "account.contactHeader": "Contact",
    "account.notificationsHeader": "Notifications and updates",
    "account.detailsHeader": "Personal details",
    "account.addressHeader": "Address",
    "account.companyInfoHeader": "Company information",
    "account.BusinessAddressHeader": "Business address",
    "account.inhabitantAmountHeader": "Number of people registered at address",
    "account.inhabitantAmountDescription":
      "You can see how many people are registered at your address. Is this number incorrect? Then you can ask the municipality to conduct an address investigation. You can also cancel an address investigation.",
    "account.edit": "Edit",
    "account.cancel": "Cancel",
    "account.save": "Save",
    "account.detail.contact": "Contact",
    "account.detail.contact.description":
      "Here you will find your email address and phone number by which we can reach you.",
    "account.detail.meldingen": "Notifications",
    "account.detail.meldingen.description":
      "Configure which notifications you wish to receive and how.",
    "account.detail.persoonsgegevens": "Personal data",
    "account.detail.persoonsgegevens.description":
      "These are your personal details such as your name, BSN, etc.",
    "account.detail.adres": "Address",
    "account.detail.adres.description":
      "These are your address details; you can also notify us of a relocation here.",
    "account.detail.emailadres": "Email address",
    "account.detail.emailadres.error": "enter a valid email address",
    "account.detail.telefoonnummer": "Telephone number",
    "account.detail.telefoonnummer.error": "This is not a valid number",
    "account.detail.telefoonnummer.error.invalidChars":
      "Use only 0-9 and optionally a '+'",
    "account.detail.validation.success.title":
      "Success. You have submitted your change.",
    "validationForm.description":
      "We have sent you a code to {email}. Enter the code below to confirm your new email address. Note! The code may have ended up in your spam folder.",
    "validationForm.label": "Verification code",
    "validationForm.labelDescription": "The code expires in {time}",
    "validationForm.error": "Please enter the verification code.",
    "validationForm.cancel": "Resend code",
    "validationForm.timeError.Title": "Verification code expired",
    "validationForm.timeError.Text":
      "The verification code has expired. Request a new code to continue.",
    "validationForm.validationError.Title": "Invalid verification code",
    "validationForm.validationError.Text":
      "The verification code is invalid. Request a new code to continue.",
    "account.detail.aanmaakkanaal": "Email notifications",
    "account.detail.aanmaakkanaal.description":
      "Is your choice set to no? Then you will still receive emails. This is because not all of the municipality's systems are connected yet to MijnDenHaag.",
    "account.detail.aanmaakkanaal.true": "Yes",
    "account.detail.aanmaakkanaal.false": "No",
    "account.detail.firstNames": "First names",
    "account.detail.lastName": "Last name",
    "account.detail.gender": "Gender",
    "account.detail.citizenServiceNumber": "Citizen service number (BSN)",
    "account.detail.dateOfBirth": "Date of birth",
    "account.detail.countryOfBirth": "Country of birth",
    "account.detail.nationality": "Nationality",
    "account.detail.confidentialityOfPersonalData":
      "Confidentiality of personal data",
    "account.detail.confidentialityOfPersonalData.true": "Yes",
    "account.detail.confidentialityOfPersonalData.false": "No",
    "account.detail.street": "Street",
    "account.detail.postalCodeAndCity": "Postal code and place of residence",
    "account.detail.aanvangsDatum": "Start date",
    "account.detail.inhabitantAmount": "Number of people at your home address",
    "account.detail.kvkNumber": "Chamber of Commerce number",
    "account.detail.companyName": "Company name",
    "account.detail.legalForm": "Legal form",
    "account.detail.emailadres.modal.toevoegen": "Add email address",
    "account.detail.emailadres.modal.cancel": "Cancel",
    "account.detail.emailadres.modal.confirm": "Save",
    "account.detail.emailadres.modal.text":
      "So that we can send you notifications by email.",
    "account.detail.telefoonnummer.modal.toevoegen": "Add phone number",
    "account.detail.telefoonnummer.modal.cancel": "Cancel",
    "account.detail.telefoonnummer.modal.confirm": "Save",
    "account.detail.telefoonnummer.modal.text":
      "So that we can send you notifications by phone.",
    "account.detail.notification.form.post.title": "Post",
    "account.detail.notification.form.post.true": "Yes",
    "account.detail.notification.form.post.label":
      "Notifications about your affairs",
    "account.detail.notification.form.post.description":
      "You will always receive physical mail when a decision has been made.",
    "account.detail.notification.form.email.title": "Email",
    "account.detail.notification.form.email.label":
      "Notifications about your affairs",
    "account.detail.notification.form.email.true": "Yes",
    "account.detail.notification.form.email.false": "No",
    "account.detail.notification.form.email.description":
      "You will always receive a confirmation of receipt, decision, and task via email.",
    "account.detail.notification.form.email.fieldvalue":
      "Receive status changes by email",
    "account.detail.notification.form.save": "Save changes",
    "account.detail.contactform.email": "Email address",
    "account.detail.contactform.telefoonnummer": "Phone number",
    "account.adres.links.addressResearchRequest": "Request investigation",
    "account.persoonsgegevens.links.changeInUseOfSurname":
      "Request a change in the use of your surname",
    "account.adres.links.changeRegisteredGender":
      "Change your registered gender",
    "account.adres.links.reportChangeOfAddress": "Report your move",
    "account.detail.wijzigingenBrp": "Changes and requests BRP",
    "account.wijzigingEnAanvragenBRP.links.addressResearchMoreInfo":
      "Request address investigation",
    "account.wijzigingEnAanvragenBRP.links.requestForChangeBrpInfo":
      "Change personal data in the BRP",
    "account.wijzigingEnAanvragenBRP.links.requestConfidentialityOfDataInfo":
      "Request to keep data confidential",
    "account.pageIndex.title": "On this page",
    "forms.listSubHeader": "Available forms",
    "tasksList.viewAll": "View all action items",
    "tasksList.fetchError": "Something went wrong, please try again later.",
    "tasksList.empty": "There are no open action items.",
    "taskDetails.fetchError": "Something went wrong, please try again later.",
    "taskDetails.errorTitle": "The form cannot be opened",
    "taskDetails.errorDescription":
      "The data for this task could not be read. Please try again later.",
    "taskDetails.completeTitle": "Action item completed",
    "taskDetails.completeDescription":
      "The action item is successfully completed.",
    "task.portaalformulier.button": "Provide information",
    "task.ogonebetaling.button": "Pay",
    "task.ogonebetaling.niet-beschikbaar":
      "Paying is not available at the moment.",
    "task.url.button": "Go to task",
    "task.url.nieuwVenster": "(opens in a new window)",
    "task.fetchError": "There was an error, try again later.",
    "task.completeTitle": "Action item completed",
    "task.completeDescription": "The action item is successfully completed.",
    "task.paymentFailureText":
      "Unfortunately the payment was not successful. Try again later.",
    "task.paymentFailureTitle": "Payment failed",
    "task.paymentSuccessText":
      "You will receive a confirmation email as soon as possible.",
    "task.paymentSuccessTitle": "Success, you have paid.",
    "overviewpage.title": "Welcome",
    "overview.subTitle": "Authorised for",
    "overviewpage.paragraph":
      "In the NL-portal you can arrange your personal affairs yourself when it suits you. For example, you can pay your bills and see when your application is ready.",
    "overviewpage.casesTitle": "My procedures",
    "overviewpage.noEmail.title": "No email address",
    "overviewpage.noEmail.text":
      "Enter your email address. The municipality will then be able to send you important messages. For example, about your application or other current procedures.",
    "overviewpage.noEmail.text.button": "Enter email address",
    "overviewpage.noEmailVerified.title": "Confirm your email address",
    "overviewpage.noEmailVerified.text":
      "Your email address has not yet been confirmed. This is necessary to be able to contact you.",
    "overviewpage.noEmailVerified.text.button": "Confirm email address",
    "actionLabels.today": "today",
    "actionLabels.yesterday": "yesterday",
    "actionLabels.before": "before",
    "actionLabels.approachingDeadlineDay": "{days} day left",
    "actionLabels.approachingDeadlineDays": "{days} days left",
    "tableList.viewAll": "View all items ({total})",
    "tableList.fetchError": "Something went wrong, please try again later.",
    "tableList.empty": "There are no items available.",
    "tableList.link": "View",
    "actionList.title": "What I can arrange",
    "linkList.title": "Also see",
    "documentsList.title": "Documents",
    "documentsList.fetchError": "Something went wrong, please try again later.",
    "documentsList.empty": "There are no documents.",
    "descriptionList.title": "Details",
    "descriptionList.fetchError":
      "Something went wrong, please try again later.",
    "descriptionList.empty": "There are no details available.",
    "messagesList.fetchError": "Something went wrong, please try again later.",
    "messagesList.empty": "There are no messages.",
    "messagesList.subject": "Subject",
    "messagesList.date": "Message date",
    "messagesList.new": "New",
    "messageContent.fetchError":
      "Something went wrong, please try again later.",
    "searchForm.tasks.searchLabel": "Search for a action item",
    "searchForm.tasks.searchButton": "Search",
    "searchForm.tasks.totalElements": "{total} action items",
    "searchForm.tasks.totalElements.singular": "{total} action item",
    "searchForm.cases.searchLabel": "Search for a procedure",
    "searchForm.cases.searchButton": "Search",
    "searchForm.cases.totalElements": "{total} procedures",
    "searchForm.cases.totalElements.singular": "{total} procedure",
    "searchForm.messages.searchLabel": "Search for a message",
    "searchForm.messages.searchButton": "Search",
    "searchForm.messages.totalElements": "{total} messages",
    "searchForm.messages.totalElements.singular": "{total} message",
    "auth.inactive.title": "Do you want to stay logged in?",
    "auth.inactive.text":
      "You have been inactive for 10 minutes. You will soon be automatically logged out of the secure environment. If you have entered any data, it will be lost. Click 'Stay logged in' to continue or 'Log out' to stop.",
    "auth.inactive.close": "Close",
    "auth.inactive.logout": "Log out",
    "auth.inactive.stayLoggedIn": "Stay logged in",
    "auth.login.title": "Log in",
    "auth.login.intro":
      "Log in to manage your cases and data with your municipality easily, quickly and securely.",
    "auth.login.gebruikersnaam": "Log in with username and password",
    "auth.login.knop": "Log in",
    "auth.login.gemachtigd.vraag": "Are you authorised to act for someone?",
    "auth.login.digid.geen": "No DigiD?",
    "auth.login.digid.aanvragen": "Apply for DigiD",
    "auth.login.ondertitel.digid": "Show who you are",
    "auth.login.mislukt": "Logging in failed. Please try again.",
    "auth.login.geannuleerd":
      "You cancelled logging in. To log in, choose a login method below.",
    "auth.login.digid.gemachtigde":
      "Log in as an authorised representative instead.",
    "auth.login.verlopen":
      "Your session has expired. Log in again to continue.",
    "auth.login.fout":
      "We cannot check whether you are logged in right now. Please try again later.",
    "auth.login.ondertitel.yivi": "Log in with the Yivi app on your phone.",
    "auth.login.ondertitel.eherkenning": "Log in on behalf of your company.",
    "auth.login.kaart.digid": "Log in with DigiD",
    "auth.login.kaart.yivi": "Log in with Yivi",
    "auth.login.kaart.eherkenning": "Log in with eHerkenning",
    "form.cancel": "Cancel",
    "form.submit": "Submit",
    "form.success.title": "Success",
    "form.success.text": "Your request has been processed successfully.",
    "form.error.title": "Something went wrong",
    "form.error.text": "Please try again later.",
    "quickLinks.title": "Quick links to",
    "footer.legal.privacy": "Privacy",
    "footer.legal.privacy.url":
      "https://www.denhaag.nl/en/data-protection-declaration/",
    "footer.legal.voorwaarden": "Terms of use",
    "footer.legal.voorwaarden.url": "https://www.denhaag.nl/en/terms-of-use/",
    "footer.legal.proclaimer": "Proclaimer",
    "footer.legal.proclaimer.url": "https://www.denhaag.nl/en/proclaimer/",
    "footer.legal.toegankelijkheid": "Accessibility",
    "footer.legal.toegankelijkheid.url":
      "https://www.denhaag.nl/en/toegankelijkheidsverklaring/",
    "footer.legal.cookies": "Cookies",
    "footer.legal.cookies.url": "https://www.denhaag.nl/en/cookie-statement/",
    "footer.legal.vacatures": "Vacancies",
    "footer.legal.vacatures.url": "https://werkenvoor.denhaag.nl/",
    "footer.legal.pers": "Press",
    "footer.legal.pers.url": "https://www.denhaag.nl/pers",
    "footer.contact.title": "Contact",
    "footer.contact.telefoon": "Call us",
    "footer.contact.formulier": "Ask a question",
    "footer.contact.formulier.url": "#url",
    "footer.contact.buttonlabel": "Contact page",
    "footer.contact.button.url": "#url",
    "formio.fileUpload.error": "An error occurred while uploading the file.",
    "formio.fileUpload.text": "Drag your file here or",
    "formio.fileUpload.buttonLabel": "Choose a file",
    "pageTitles.afval": "My waste",
    "breadcrumb.afval": "My waste",
    "afval.title": "My waste",
    "afval.subtitle":
      "See how much waste you have put out at your home address.",
    "afval.jaar.label": "Tax year",
    "afval.adres.title": "Your home address",
    "afval.adres.woonadres": "Home address",
    "afval.adres.inschrijfdatum": "Registered since",
    "afval.adres.uitleg": "We only show the waste of your own home address.",
    "afval.adres.toon": "Check your home address",
    "afval.adres.verberg": "Hide your home address",
    "afval.periode.begint":
      "In {jaar} you see data from {datum}. That is the day you moved to this address.",
    "afval.periode.onvolledig":
      "The exact registration date at your home address is unknown. As a result, not all data may be shown. Is this wrong? Then <contact>contact the municipality</contact>.",
    "afval.geleegd.title": "When was your bin emptied?",
    "afval.geleegd.datum": "Date",
    "afval.geleegd.afvalsoort": "Waste type",
    "afval.geleegd.kg": "Weight (kg)",
    "afval.geleegd.empty": "Your bin was not emptied in {jaar}.",
    "afval.geleegd.aantal": "Emptied {aantal} times",
    "afval.stortingen.title": "Deposits in collection containers",
    "afval.stortingen.datum": "Date",
    "afval.stortingen.afvalsoort": "Waste type",
    "afval.stortingen.container": "Container",
    "afval.stortingen.liters": "Litres",
    "afval.stortingen.empty": "No deposits were registered in {jaar}.",
    "afval.stortingen.aantal": "{aantal} deposits",
    "afval.totaal.title": "Total per waste type",
    "afval.totaal.afvalsoort": "Waste type",
    "afval.totaal.eenheid": "Unit",
    "afval.totaal.totaal": "Total",
    "afval.eenheid.kg": "kg",
    "afval.eenheid.liter": "litres",
    "afval.laden": "Loading your waste data",
    "afval.fout.AFVAL_GEEN_ADRES.title": "No home address was found",
    "afval.fout.AFVAL_GEEN_ADRES.text":
      "The personal records database has no home address for you, so we cannot show your waste. Is this wrong?",
    "afval.fout.AFVAL_INSCHRIJFDATUM_ONTBREEKT.title":
      "We do not know since when you live here",
    "afval.fout.AFVAL_INSCHRIJFDATUM_ONTBREEKT.text":
      "Your home address has no registration date. Without it we show no waste, because waste of previous residents is not yours.",
    "afval.fout.AFVAL_ADRES_ONBEKEND.title":
      "Your home address is unknown to the waste registration",
    "afval.fout.AFVAL_ADRES_ONBEKEND.text":
      "Your municipality's waste registration does not know your home address. Try again later. Does this keep happening?",
    "afval.fout.AFVAL_PERIODE_ONGELDIG.title": "We cannot show this tax year",
    "afval.fout.AFVAL_PERIODE_ONGELDIG.text":
      "Choose another tax year. The year you chose is before your registration date or in the future.",
    "afval.fout.AFVAL_NIET_BIJ_MACHTIGING.title":
      "You cannot view someone else's waste yet",
    "afval.fout.AFVAL_NIET_BIJ_MACHTIGING.text":
      "On behalf of someone else you cannot see waste here yet. Act for yourself to see your own waste.",
    "afval.fout.AFVAL_ALLEEN_VOOR_BURGER.title":
      "My waste is only for citizens",
    "afval.fout.AFVAL_ALLEEN_VOOR_BURGER.text":
      "You are logged in on behalf of an organisation. Waste data is only available to citizens, for their own home address.",
    "afval.fout.KOPPELING_FOUT.title": "We could not retrieve your waste data",
    "afval.fout.KOPPELING_FOUT.text":
      "Something went wrong at the waste registration. Try again later. Does it go wrong again?",
    "afval.fout.KOPPELING_FOUT.referentienummer":
      "Reference number: {referentienummer}",
    "afval.fout.KOPPELING_FOUT.suffix": "and give them the reference number.",
    "afval.fout.MODULE_UIT.title": "My waste is temporarily unavailable",
    "afval.fout.MODULE_UIT.text": "Please try again later.",
    "afval.fout.contact": "Contact the municipality",
    "afval.periode.title": "Your data starts at your registration",
    "afval.periode.onvolledig.title": "Not all data may be shown",
  },
};
