import {LitElement, html, css} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {notifier} from 'notifier';
import {dialogRenderer, dialogHeaderRenderer} from '@vaadin/dialog/lit.js';
import '@vaadin/button';
import '@vaadin/dialog';
import '@vaadin/text-field';
import 'qui-themed-code-block';
import {NAMESPACE, errorMessage, methodLabel, statusBadge} from './moqu-badges.js';

/**
 * Operations and examples of a spec, with a request panel that calls the mock.
 */
export class QwcMoquEndpoints extends LitElement {

    jsonRpc = new JsonRpc(NAMESPACE);

    static styles = css`
        :host {
            display: flex;
            height: 100%;
            gap: var(--lumo-space-m);
        }
        .operations {
            width: 38%;
            overflow: auto;
            border-right: 1px solid var(--lumo-contrast-10pct);
            padding-right: var(--lumo-space-s);
        }
        .operation {
            padding: var(--lumo-space-xs) var(--lumo-space-s);
            font-family: var(--lumo-font-family-monospace, monospace);
        }
        .example {
            display: flex;
            justify-content: space-between;
            align-items: center;
            padding: var(--lumo-space-xs) var(--lumo-space-s) var(--lumo-space-xs) var(--lumo-space-xl);
            border-radius: var(--lumo-border-radius-m);
            cursor: pointer;
        }
        .example:hover, .example.selected {
            background: var(--lumo-primary-color-10pct);
        }
        .problem {
            margin: 0 var(--lumo-space-s) var(--lumo-space-s) var(--lumo-space-xl);
            color: var(--lumo-warning-text-color, var(--lumo-secondary-text-color));
            font-size: var(--lumo-font-size-s);
        }
        .request {
            flex: 1;
            overflow: auto;
        }
        .row {
            display: flex;
            gap: var(--lumo-space-s);
            align-items: center;
        }
        .row vaadin-text-field {
            flex: 1;
        }
        .label {
            font-size: var(--lumo-font-size-xs);
            text-transform: uppercase;
            color: var(--lumo-secondary-text-color);
            margin: var(--lumo-space-m) 0 var(--lumo-space-xs);
        }
        .meta {
            color: var(--lumo-secondary-text-color);
            font-size: var(--lumo-font-size-s);
            margin-left: var(--lumo-space-s);
        }
        .actions {
            display: flex;
            gap: var(--lumo-space-s);
            margin-top: var(--lumo-space-s);
        }
        .method {
            display: inline-block;
            min-width: 4.5em;
            font-weight: 600;
        }
        .method-get { color: var(--lumo-success-text-color); }
        .method-post { color: var(--lumo-warning-text-color, var(--lumo-body-text-color)); }
        .method-put, .method-patch { color: var(--lumo-primary-text-color); }
        .method-delete { color: var(--lumo-error-text-color); }
        .muted {
            color: var(--lumo-secondary-text-color);
        }
    `;

    static properties = {
        configKey: {},
        baseUrl: {},
        revision: {type: Number},
        _endpoints: {state: true},
        _selected: {state: true},
        _method: {state: true},
        _url: {state: true},
        _response: {state: true},
        _sending: {state: true},
        _mapping: {state: true}
    };

    updated(changed) {
        if (this.configKey && (changed.has('configKey') || changed.has('revision'))) {
            this._load(changed.has('configKey'));
        }
    }

    _load(specChanged) {
        this.jsonRpc.getEndpoints({configKey: this.configKey}).then(response => {
            this._endpoints = response.result;
            const examples = this._endpoints.flatMap(e => e.examples);
            // Keep the selection across reloads when the example still exists.
            const kept = !specChanged && this._selected
                && examples.find(e => e.name === this._selected.name && e.url === this._selected.url);
            if (kept) {
                this._selected = kept;
            } else if (examples.length > 0) {
                this._select(examples[0]);
            } else {
                this._selected = null;
            }
        }).catch(e => notifier.showErrorMessage(errorMessage(e, 'Cannot load the endpoints')));
    }

    _select(example) {
        this._selected = example;
        this._method = example.method;
        this._url = example.url;
        this._response = null;
    }

    render() {
        if (!this._endpoints) {
            return html``;
        }
        return html`
            <div class="operations">${this._endpoints.map(e => this._renderEndpoint(e))}</div>
            <div class="request">${this._renderRequest()}</div>
            <vaadin-dialog .opened="${this._mapping != null}" width="70vw"
                @closed="${() => this._mapping = null}"
                ${dialogHeaderRenderer(() => html`WireMock mapping`, [])}
                ${dialogRenderer(() => html`<qui-themed-code-block mode="json" .content="${this._mapping || ''}"
                    showLineNumbers></qui-themed-code-block>`, [this._mapping])}>
            </vaadin-dialog>`;
    }

    _renderEndpoint(endpoint) {
        return html`
            <div class="operation">${methodLabel(endpoint.method)}${endpoint.path}</div>
            ${endpoint.examples.map(example => html`
                <div class="example ${this._selected === example ? 'selected' : ''}" @click="${() => this._select(example)}">
                    <span>${example.name}</span>${statusBadge(example.status)}
                </div>`)}
            ${endpoint.problem ? html`
                <div class="problem" title="Add an example in the Contract tab to create a stub.">⚠ ${endpoint.problem}</div>` : ''}`;
    }

    _renderRequest() {
        if (!this._selected) {
            return html`<span class="muted">This spec has no examples yet. Add one in the Contract tab.</span>`;
        }
        return html`
            <div class="label">Request</div>
            <div class="row">
                ${methodLabel(this._method)}
                <vaadin-text-field .value="${this._url}" @value-changed="${e => this._url = e.detail.value}"
                    @keydown="${e => e.key === 'Enter' && this._send()}"></vaadin-text-field>
                <vaadin-button theme="primary" ?disabled="${this._sending}" @click="${this._send}">Send</vaadin-button>
            </div>
            ${this._response ? this._renderResponse() : ''}
            <div class="actions">
                <vaadin-button theme="tertiary" @click="${this._copyCurl}">Copy curl</vaadin-button>
                <vaadin-button theme="tertiary" @click="${this._showMapping}">View WireMock mapping</vaadin-button>
                <vaadin-button theme="tertiary" @click="${this._download}">Download mappings</vaadin-button>
            </div>`;
    }

    _renderResponse() {
        const r = this._response;
        const contentType = r.headers['content-type'];
        return html`
            <div class="label">Response</div>
            <div>${statusBadge(r.status)}<span class="meta">${r.millis} ms${contentType ? ` · ${contentType}` : ''}</span></div>
            ${r.body ? html`<qui-themed-code-block mode="${contentType && contentType.includes('json') ? 'json' : 'text'}"
                .content="${this._pretty(r.body, contentType)}"></qui-themed-code-block>` : ''}`;
    }

    _send() {
        this._sending = true;
        this.jsonRpc.send({method: this._method, url: this._url})
            .then(response => this._response = response.result)
            .catch(e => notifier.showErrorMessage(errorMessage(e, 'Request failed')))
            .finally(() => this._sending = false);
    }

    _copyCurl() {
        navigator.clipboard.writeText(`curl -i -X ${this._method} '${this.baseUrl}${this._url}'`)
            .then(() => notifier.showInfoMessage('Copied'));
    }

    _showMapping() {
        this.jsonRpc.getMappings({configKey: this.configKey}).then(response => this._mapping = response.result);
    }

    _download() {
        this.jsonRpc.getMappings({configKey: this.configKey}).then(response => {
            const link = document.createElement('a');
            link.href = URL.createObjectURL(new Blob([response.result], {type: 'application/json'}));
            link.download = `${this.configKey}-wiremock-mappings.json`;
            link.click();
            URL.revokeObjectURL(link.href);
        });
    }

    _pretty(body, contentType) {
        if (contentType && contentType.includes('json')) {
            try {
                return JSON.stringify(JSON.parse(body), null, 2);
            } catch (e) {
                return body;
            }
        }
        return body;
    }
}

customElements.define('qwc-moqu-endpoints', QwcMoquEndpoints);
