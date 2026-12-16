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
import { Components } from "@formio/js";
import { Root, createRoot } from "react-dom/client";
import { useEffect, useState } from "react";
import { get } from "lodash-es";
import { FormField } from "@gemeente-denhaag/form-field";
import { FormLabel } from "@gemeente-denhaag/form-label";
import { LocalizationProvider } from "@nl-portal/nl-portal-localization";
import {
  useSession,
  useSessieFetch,
} from "@nl-portal/nl-portal-authentication";
import { FileUpload } from "@gemeente-denhaag/file-upload";
import { File } from "@gemeente-denhaag/file";
import { Alert } from "@gemeente-denhaag/alert";
import { Paragraph } from "@utrecht/component-library-react";
import { FormattedMessage, useIntl } from "react-intl";
import { PortaalFout, vertaalRestAntwoord } from "@nl-portal/nl-portal-api";

export interface UploadedFile {
  id?: string;
  url?: string;
  name: string;
  size: number;
  isUploaded?: boolean;
}

interface PortalFileUploadProps {
  id: string;
  label?: string;
  hideLabel?: boolean;
  context: object;
  multiple: boolean;
  onChange: (fileList: UploadedFile[]) => void;
  onUploadStart: (upload: Promise<void>) => void;
  onUploadEnd: (upload: Promise<void>) => void;
  informatieobjecttype?: string;
  initialValue?: UploadedFile[];
  taakId?: string;
  /** Form.io rendert dit buiten de React-boom van de app; TaskDetailsPage geeft daarom zijn sessieFetch mee via de Form.io-opties. */
  sessieFetch?: ReturnType<typeof useSessieFetch>;
}

export const PortalFileUpload = ({
  id,
  label,
  hideLabel,
  context,
  multiple,
  onChange,
  onUploadStart,
  onUploadEnd,
  informatieobjecttype,
  initialValue = [],
  taakId,
  sessieFetch: meegegevenSessieFetch,
}: PortalFileUploadProps) => {
  const eigenSessieFetch = useSessieFetch();
  const sessieFetch = meegegevenSessieFetch ?? eigenSessieFetch;
  const { markeerVerlopen } = useSession();

  useEffect(() => {
    if (import.meta.env.DEV && !meegegevenSessieFetch && !markeerVerlopen) {
      // eslint-disable-next-line no-console -- ontwikkelwaarschuwing: een uploader buiten de React-boom zonder meegegeven sessieFetch meldt een verlopen sessie niet.
      console.warn(
        "PortalFileUpload draait zonder sessieFetch en buiten een SessionProvider: een 401 of 403 bij het uploaden meldt de sessie niet als verlopen. Geef options.sessieFetch mee aan het Form.io-formulier (zie TaskDetailsPage).",
      );
    }
  }, [meegegevenSessieFetch, markeerVerlopen]);
  // De uitkomst van de laatste mislukte upload (ADR 0028); `undefined` is geen fout.
  const [error, setError] = useState<PortaalFout>();
  const [fileList, setFileList] = useState<UploadedFile[]>(initialValue);

  const intl = useIntl();

  const handleError = (
    tempId?: string,
    fout: PortaalFout = { uitkomst: "onverwacht" },
  ) => {
    setError(fout);

    if (tempId) {
      setFileList((prev) => prev.filter((item) => item.id !== tempId));
    }
  };

  const interpolateInformatieobjectUrl = (url: string) =>
    url.replace(
      /({{\s*(.*?)\s*}})/g,
      (input, _capturedTemplate, capturedPath) => {
        const value = get(context, capturedPath);

        return value ?? input;
      },
    );

  const uploadFile = (file: File) => {
    // eslint-disable-next-line no-restricted-properties -- deze component draait binnen Form.io, buiten de React-boom, en kan ApiContext dus niet lezen; ApiProvider legt het REST-pad (geen sessiegegeven) hier neer. Zie #707.
    const restUri = sessionStorage.getItem("REST_URI");
    const uploadLink = `${restUri}/taak/${taakId}/document/content`;
    setError(undefined);
    const formData = new FormData();
    formData.append("file", file);

    if (informatieobjecttype) {
      formData.append(
        "informatieobjecttype",
        interpolateInformatieobjectUrl(informatieobjecttype),
      );
    }

    const tempId = crypto.randomUUID();
    const tempItem: UploadedFile = {
      id: tempId,
      name: file.name,
      size: file.size,
      isUploaded: false,
    };

    setFileList((prev) => (multiple ? [tempItem, ...prev] : [tempItem]));

    // Multipart-upload: niet via de GraphQL-client van ApiProvider mogelijk.
    const upload = sessieFetch(uploadLink, {
      method: "POST",
      body: formData,
    })
      .then(async (response) => {
        if (!response.ok) {
          handleError(tempId, await vertaalRestAntwoord(response));
          return;
        }

        const jsonResponse = await response.json();
        const uploadedFile: UploadedFile = {
          url: jsonResponse?.url,
          name: file.name,
          size: file.size,
        };

        setError(undefined);

        setFileList((prev) =>
          prev.map((item) =>
            item.id === tempId
              ? { ...item, ...uploadedFile, isUploaded: true }
              : item,
          ),
        );
      })
      .catch(() => {
        handleError(tempId);
      });

    // Inform Form.io that a file upload is in progress.
    onUploadStart(upload);

    void upload.finally(() => {
      // Letting Form.io know that the file upload has completed.
      onUploadEnd(upload);
    });
  };

  useEffect(() => {
    onChange(fileList);
  }, [fileList, onChange]);

  return (
    <FormField invalid={error !== undefined}>
      {!hideLabel && label && <FormLabel htmlFor={id}>{label}</FormLabel>}
      {error && (
        <Alert
          close={() => {
            setError(undefined);
          }}
          text={
            <Paragraph>
              <FormattedMessage
                id={
                  error.uitkomst === "onverwacht"
                    ? "formio.fileUpload.error"
                    : `fout.${error.uitkomst}`
                }
              />
            </Paragraph>
          }
          title={intl.formatMessage({ id: "form.error.title" })}
          variant="error"
        />
      )}
      {(multiple || fileList.length === 0) && (
        <FileUpload
          id={id}
          buttonLabel={intl.formatMessage({
            id: "formio.fileUpload.buttonLabel",
          })}
          text={intl.formatMessage({ id: "formio.fileUpload.text" })}
          onFilesSelected={(files) =>
            Array.from(files || []).forEach(uploadFile)
          }
          multiple={multiple}
        />
      )}
      {fileList.map((file) => (
        <File
          key={file.id}
          name={file.name}
          size={String(file.size)}
          onClick={() =>
            setFileList((prev) => prev.filter((item) => item.id !== file.id))
          }
          removable
          loading={!file.isUploaded}
        />
      ))}
    </FormField>
  );
};
const FieldComponent = Components.components.field;

class FormIoUploader extends FieldComponent {
  private reactRoot: Root | null;
  private pendingUploads = new Set<Promise<void>>();

  constructor(component: any, options: any, data: any) {
    super(component, options, data);
    this.reactRoot = null;

    this.noField = true;

    if (this.component.multipleFiles === undefined) {
      this.component.multipleFiles = true;
    }

    this.component.multiple = true; // Must be true to force formio to accept arrays as valid input value for this field type
  }

  static get builderInfo() {
    return {
      title: "Portal File Upload",
      group: "basic",
      icon: "upload",
      schema: FormIoUploader.schema(),
    };
  }

  static schema() {
    return FieldComponent.schema({
      type: "portalFileUpload",
    });
  }

  static register: () => void = () => {
    Components.addComponent("portalFileUpload", FormIoUploader);
  };

  get emptyValue(): UploadedFile[] {
    return [];
  }

  onChangeHandler = (files: UploadedFile[]) => {
    if (this.shouldConditionallyClear()) return;

    this.updateValue(files, undefined);
  };

  onUploadStartHandler = (upload: Promise<void>) => {
    this.pendingUploads.add(upload);
    this.emit("fileUploadingStart", upload);
  };

  onUploadEndHandler = (upload: Promise<void>) => {
    if (!this.pendingUploads.delete(upload)) return;

    this.emit("fileUploadingEnd", upload);
  };

  deleteValue() {
    super.deleteValue();
    this.pendingUploads?.forEach(this.onUploadEndHandler);
  }

  render() {
    return super.render(`<div ref="react"></div>`);
  }

  attach(element: Element) {
    const baseAttachResult = super.attach(element);

    this.loadRefs(element, { react: "single" });

    const mountEl = (this.refs as any)?.react as Element | undefined;
    if (!mountEl) return baseAttachResult;

    this.reactRoot?.unmount();
    this.reactRoot = createRoot(mountEl);

    this.reactRoot.render(
      <LocalizationProvider>
        <PortalFileUpload
          id={`${this.component.id}-${this.component.key}`}
          label={this.component.label}
          hideLabel={this.component.hideLabel}
          context={this.data}
          multiple={this.component.multipleFiles}
          onChange={this.onChangeHandler}
          onUploadStart={this.onUploadStartHandler}
          onUploadEnd={this.onUploadEndHandler}
          informatieobjecttype={this.component.informatieobjecttype || ""}
          initialValue={this.dataValue}
          taakId={this.options.taakId}
          sessieFetch={this.options.sessieFetch}
        />
      </LocalizationProvider>,
    );

    return baseAttachResult;
  }

  detach() {
    this.reactRoot?.unmount();
    this.reactRoot = null;
    return super.detach();
  }
}

export default FormIoUploader;
