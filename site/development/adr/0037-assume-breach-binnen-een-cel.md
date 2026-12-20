# 37. Assume breach binnen een cel: de celgrens is de scheiding

## Status

Voorgesteld (2026-12-20, [#1314](https://github.com/pinkroccade/nl-portal/issues/1314), onderdeel van epic
[#1311](https://github.com/pinkroccade/nl-portal/issues/1311)). De architect zet deze ADR op *Geaccepteerd* na
beoordeling. Vult [ADR 0021](./0021-gedeelde-multi-tenant-runtime-met-cellen.md) aan (restrisico ASVS 13.3.2) en past
[ADR 0032](./0032-assume-breach-als-aanvulling-op-asvs.md) toe op het scenario "één backend-pod is overgenomen".
Onderbouwing: [`assume-breach-impactanalyse.md`](../research/assume-breach-impactanalyse.md).

## Context

Binnen een cel delen tenants de sessieopslag (Redis), de sessiesleutel en de geheimen van de
cel. ADR 0021 noemt dat al als restrisico, maar er was geen besluit per geheim en per opslag. Dit besluit beantwoordt
voor het scenario "één backend-pod is overgenomen" de vraag: scheiden we tenants binnen een cel, of aanvaarden we dat
de celgrens de scheiding is?

Wat een overgenomen pod kan lezen, is wat de pod voor zijn werk nodig heeft: de geheimen van alle tenants van de cel,
de clientsleutels van die tenants, het Redis-wachtwoord en de sessiesleutel. De identiteit in de portaalsessie staat
versleuteld in Redis, met als aanvullende geauthenticeerde data het sessie-ID en de OIN van de tenant. Een waarde is dus
niet naar een andere sessie of tenant te verplaatsen. Volgens ADR 0022 is de Redis-sleutel het sessie-ID onder één
naamruimte van Spring Session; de tenant is een attribuut van de sessie.

Dit document beschrijft eigenschappen en besluiten, geen aanvalspaden: details van open zwakke plekken blijven buiten de publieke repo, zoals epic [#1311](https://github.com/pinkroccade/nl-portal/issues/1311) vraagt.

## Beslissing

De **celgrens is de scheiding tussen tenants**. Binnen een cel scheiden we tenants niet cryptografisch of per opslag;
we beperken de cel in omvang, maken herstel snel en bewijzen dat herstel werkt.

| Geheim of opslag | Besluit | Onderbouwing |
|---|---|---|
| Tenantgeheimen | Bewust geaccepteerd binnen de cel | De pod heeft ze nodig om te werken |
| Clientsleutels (`private_key_jwt`) | Bewust geaccepteerd binnen de cel | Idem; alle mappen van de cel zijn in de pod leesbaar |
| Sessiesleutel (één per cel) | Bewust geaccepteerd; **geen sleutel per tenant** | Zie alternatief 1 |
| Redis, sessie-identiteit | Bewust geaccepteerd: één ACL-gebruiker per cel; **geen ACL per tenant** | Zie alternatieven 2 en 3 |
| Redis en cloud gateway tussen cellen | **Vereist**: nooit gedeeld tussen cellen. Vastgelegd in de [productietopologie](../../hosting-en-configuratie/kubernetes/referentie-productietopologie.md) ([#1316](https://github.com/pinkroccade/nl-portal/issues/1316)); nog niet geverifieerd op een cluster | De celgrens geldt alleen als zij haar niet doorbreken |

Een tenant met hogere eisen krijgt een **eigen cel** (een cel met één tenant, ADR 0021). Dat is het middel voor
scheiding; er komt geen tweede mechanisme binnen de cel.

De schade na een overname beperken en herstellen we met vervolgwerk:

- Sessies van één tenant in één keer ongeldig maken: [#1344](https://github.com/pinkroccade/nl-portal/issues/1344).
- Draaiboek voor een overgenomen pod of cel: [#1345](https://github.com/pinkroccade/nl-portal/issues/1345).
- Rotatieproef voor sessiesleutel en clientsleutel: [#1346](https://github.com/pinkroccade/nl-portal/issues/1346).
- Eisen aan Redis en cloud gateway per cel: in de productietopologie van [#1316](https://github.com/pinkroccade/nl-portal/issues/1316).

**Beheerpoort ([#1313](https://github.com/pinkroccade/nl-portal/issues/1313)).** De beheerpoort steunt op een eigen poort, netwerkscheiding en Basic met een statische credential. Een clientcertificaat (mTLS) is een optionele tweede laag (`nl-portal.beheer.mtls`, standaard uit). Zonder die laag blijft ASVS 8.4.2 (L3) een restrisico (niveau L2, L3 streef). Ook mét die laag is het een restrisico als de truststore te breed is: de applicatie eist een truststore, maar ziet niet of die alleen de client-CA bevat. Loopt het beheerverkeer via Istio-mTLS, dan hoeft de applicatie het niet dubbel te doen ([#1316](https://github.com/pinkroccade/nl-portal/issues/1316)).

## Threat model van de cel (aangenomen inbreuk: één backend-pod)

Per geheim of opslag: wat de overgenomen pod bereikt, en wat beperkt, ontdekt en herstelt. Alleen eigenschappen, geen paden.

| Geheim of opslag | Bereik vanuit één pod | Beperkt door | Ontdekken | Herstellen |
|---|---|---|---|---|
| Tenantgeheimen | Alle tenants van de cel | De cel krijgt alleen de geheimen van haar eigen tenants (volgens ADR 0021; niet in de chart geverifieerd); omvang van de cel | Voorgesteld, nog niet gebouwd: beveiligingsevents als meter (impactanalyse, gat 1-C) | Roteren, rollende herstart van de cel; [#1345](https://github.com/pinkroccade/nl-portal/issues/1345), [#1346](https://github.com/pinkroccade/nl-portal/issues/1346) |
| Clientsleutels | Alle tenants van de cel | Per tenant gecontroleerd; dezelfde sleutel bij twee tenants laat de runtime niet starten | Loginevents van de identity provider ([#801](https://github.com/pinkroccade/nl-portal/issues/801)) | Twee-sleutelsproces; [#1346](https://github.com/pinkroccade/nl-portal/issues/1346) |
| Sessiesleutel | Alle sessies van de cel | Tenant en sessie zitten in de aanvullende data; sleutelring voor rotatie | Geen eigen signaal | Nieuwe actieve sleutel, oude eruit; [#1346](https://github.com/pinkroccade/nl-portal/issues/1346) |
| Redis | Alle sessies van de cel | Eén ACL-gebruiker per cel; geen persistentie (eis in de README van de chart, niet door de chart afgedwongen); versleutelde identiteit | Geheugenmeting | Redis legen of sessies per tenant ongeldig maken; [#1344](https://github.com/pinkroccade/nl-portal/issues/1344) |
| Andere cel | Niets | Celgrens: eigen geheimen, eigen Redis | n.v.t. | n.v.t. |

## Overwogen alternatieven

1. **Sessiesleutel per tenant, afgeleid van de master-sleutel (HKDF over het tenant-id).** Afgewezen. De master-sleutel
   staat in dezelfde pod. Een overgenomen pod leidt de sleutel van elke tenant zelf af, dus de maatregel beperkt de
   schade niet. De binding aan de tenant bestaat al via de aanvullende geauthenticeerde data. Het zou pas helpen als de
   master-sleutel buiten de pod blijft (een externe sleutelkluis per tenant); dat is een ander ontwerp en bewust buiten
   dit besluit gehouden.
2. **Redis-ACL op een sleutelprefix per tenant.** Afgewezen. De sleutel is het sessie-ID onder de naamruimte van Spring
   Session (ADR 0022, "Correctie na de bouw"); een prefix per tenant gaat tegen dat beheer in. Ook zou de pod de
   inloggegevens van alle tenants nodig hebben, dus een overgenomen pod houdt toegang tot alles. Een ACL per tenant zou wel helpen tegen een aanvaller die alleen
   Redis bereikt, zonder de pod; dat geval (een overgenomen buurcomponent) dekt de versleuteling met aanvullende
   geauthenticeerde data al: zonder de sessiesleutel levert Redis alleen ciphertext.
3. **Een Redis per tenant.** Afgewezen. Dat botst met het celmodel: een cel deelt de runtime en haar voorzieningen.
4. **Alles per tenant scheiden binnen de cel.** Afgewezen. Dat is een eigen cel met meer stappen; het celmodel biedt
   dat al.

## Gevolgen

- ADR 0021 verwijst naar dit besluit voor het restrisico ASVS 13.3.2.
- De omvang van een cel en de keuze voor een eigen cel zijn de hefbomen voor tenants met hogere eisen; de beheerders van
  een tenant sturen daar in de inrichting op. De kosten en het aantal cellen zijn open punten van ADR 0021.
- De beheerpoort ([#1313](https://github.com/pinkroccade/nl-portal/issues/1313)) en de productietopologie
  ([#1316](https://github.com/pinkroccade/nl-portal/issues/1316)) gaan uit van de celgrens als scheiding en leggen
  eisen per cel vast.
- Geen wijziging aan code of chart in dit besluit.
- Herzien we dit besluit, dan is een sleutelkluis buiten de pod de eerste optie om te onderzoeken.
- **Niet geverifieerd:** dit besluit steunt op het lezen van code, chart en documentatie; niets is op een cluster of
  Redis gedraaid. Of beheerders Redis en gateway per cel inrichten, is hosting en nog niet bevestigd.
