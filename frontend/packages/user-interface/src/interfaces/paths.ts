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
export interface Paths {
  noMatch: string;
  overview: string;
  cases: string;
  /** `bron` is de bronsleutel (`Zaak.bron.sleutel`); zonder bron is het de route van de hoofdbron. */
  case: (id?: string | number, bron?: string) => string;
  tasks: string;
  task: (id?: string | number) => string;
  messages: string;
  message: (id?: string | number) => string;
  products: string;
  themeOverview: (themeSlug: string) => string;
  themeList: (themeSlug: string, productTypeSlug?: string) => string;
  themeDetails: (
    themeSlug: string,
    productSlug?: string,
    id?: string | number,
  ) => string;
  themeHistory: (
    themeSlug: string,
    productSlug?: string,
    id?: string | number,
  ) => string;
  themeMutate: (
    themeSlug: string,
    productSlug?: string,
    id?: string | number,
  ) => string;
  account: string;
  changeContactInfo: (type?: string) => string;
  //eslint-disable-next-line @typescript-eslint/no-explicit-any
  [key: string]: ((...args: any[]) => string) | string | undefined;
}

// De paden naar één product: details, geschiedenis en wijzigen.
type ProductPath = "themeDetails" | "themeHistory" | "themeMutate";

// Een functie die een pad genereert.
type PathFunction = (...args: never[]) => unknown;

// De parameters van een pad hebben een standaardwaarde (voor een routepatroon), waardoor `length` van de
// parametertuple alle mogelijke lengtes noemt. `Required` heft dat op: daarna is `length` het aantal
// parameters dat de functie noemt.
type ParameterCount<F extends PathFunction> = Required<Parameters<F>>["length"];

type NamesThreeParameters<F extends PathFunction> =
  ParameterCount<F> extends 3
    ? F
    : "noemt niet drie parameters: thema, producttype en id";

// TypeScript vergelijkt de parameters van een functie per positie en accepteert daarom een functie die
// er minder noemt dan Paths voorschrijft. Bij twee parameters belandt het producttype op de plek van de
// id zonder dat de compiler iets ziet (#893). Dit type maakt van die afwijking een fout bij het compileren.
// NoInfer houdt de parameters van de implementatie zichtbaar: zonder zou T tot Paths worden afgeleid en
// zou de controle alleen de interface toetsen.
type ProductPaths<T extends Paths> = {
  [K in ProductPath]: NamesThreeParameters<T[K & keyof T]>;
};

/**
 * Definieert de paden van een app en controleert bij het compileren dat elk pad naar een product alle
 * drie de parameters benoemt. Een type-annotatie (`const paths: Paths`) ziet de parameters van de
 * implementatie niet en mist de afwijking; gebruik daarom deze functie.
 */
export const definePaths = <T extends Paths>(
  paths: T & ProductPaths<NoInfer<T>>,
): T => paths;
