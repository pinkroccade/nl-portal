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
import { matchPath } from "react-router";
import { definePaths } from "@nl-portal/nl-portal-user-interface";
import { paths } from "./paths";

describe("paths", () => {
  it("leads a product link from a theme list to the product's detail page", () => {
    const productLink = paths.themeDetails(
      "parkeren",
      "vergunningen",
      "product-1",
    );
    const detailRoute = paths.themeDetails(":slug", ":productTypeSlug");

    expect(productLink).toBe("/parkeren/vergunningen/product-1");
    expect(matchPath(detailRoute, productLink)?.params).toMatchObject({
      slug: "parkeren",
      productTypeSlug: "vergunningen",
      id: "product-1",
    });
  });

  it("places the history of a product below its theme and product type", () => {
    expect(paths.themeHistory("parkeren", "vergunningen", "product-1")).toBe(
      "/parkeren/vergunningen/product-1/geschiedenis",
    );
  });

  it("places the mutate page of a product below its theme and product type", () => {
    expect(paths.themeMutate("parkeren", "vergunningen", "product-1")).toBe(
      "/parkeren/vergunningen/product-1/wijzigen",
    );
  });

  it("rejects a theme path that leaves out the product type", () => {
    definePaths({
      ...paths,
      // @ts-expect-error -- themeDetails noemt twee parameters: het producttype ontbreekt (#893)
      themeDetails: (slug = ":slug", id = ":id") => `/${slug}/${id}`,
    });
  });
});
