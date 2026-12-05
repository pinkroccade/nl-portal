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
import { useIntl } from "react-intl";
import { Heading } from "@gemeente-denhaag/heading";
import { Paragraph } from "@gemeente-denhaag/paragraph";
import { Button } from "@gemeente-denhaag/button";
import { Page } from "@gemeente-denhaag/page";
import { ResponsiveContent } from "@gemeente-denhaag/responsive-content";
import PageGrid from "./PageGrid";

interface Props {
  onRetry: () => void;
}

/**
 * Toont dat de frontendconfiguratie niet opgehaald kon worden, met een knop om
 * het opnieuw te proberen. Dit scherm vervangt het skelet dat anders eindeloos
 * bleef staan. Het gebruikt geen thema of configuratie: die zijn juist weg.
 */
const FrontendConfigError = ({ onRetry }: Props) => {
  const intl = useIntl();

  return (
    <Page>
      <ResponsiveContent className="denhaag-page-content">
        <main
          id="main-content"
          className="denhaag-page-content__main"
          aria-labelledby="frontend-config-error-title"
        >
          <PageGrid variant="small">
            <div role="alert">
              <PageGrid variant="small">
                <Heading level={1} id="frontend-config-error-title">
                  {intl.formatMessage({ id: "frontendConfigError.title" })}
                </Heading>
                <Paragraph>
                  {intl.formatMessage({
                    id: "frontendConfigError.description",
                  })}
                </Paragraph>
              </PageGrid>
            </div>
            <div>
              <Button onClick={onRetry}>
                {intl.formatMessage({ id: "frontendConfigError.retry" })}
              </Button>
            </div>
          </PageGrid>
        </main>
      </ResponsiveContent>
    </Page>
  );
};

export default FrontendConfigError;
