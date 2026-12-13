import {LitElement, html, css} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {columnBodyRenderer} from '@vaadin/grid/lit.js';
import '@vaadin/grid';
import '@vaadin/progress-bar';

/**
 * Shows the Moqu mock server and the specs it serves.
 */
export class QwcMoqu extends LitElement {

    jsonRpc = new JsonRpc(this);

    static styles = css`
        :host {
            display: flex;
            flex-direction: column;
            height: 100%;
            padding: 0 10px 10px;
        }
        .url {
            padding: 10px 0;
        }
        .problem {
            color: var(--lumo-error-text-color);
        }
        .muted {
            color: var(--lumo-secondary-text-color);
        }
        vaadin-grid {
            flex: 1;
        }
    `;

    static properties = {
        _status: {state: true}
    };

    connectedCallback() {
        super.connectedCallback();
        this.jsonRpc.getStatus().then(response => this._status = response.result);
    }

    render() {
        if (!this._status) {
            return html`<vaadin-progress-bar indeterminate></vaadin-progress-bar>`;
        }
        return html`
            <div class="url">
                ${this._status.url
                    ? html`Mock server: <a href="${this._status.url}/__admin/mappings" target="_blank">${this._status.url}</a>`
                    : html`<span class="muted">Mock server not running (quarkus.openapi-generator.moqu.devservices.enabled=false?)</span>`}
            </div>
            <vaadin-grid .items="${this._status.specs}" theme="no-border wrap-cell-content">
                <vaadin-grid-column auto-width header="Spec" path="id" resizable></vaadin-grid-column>
                <vaadin-grid-column auto-width header="Stubs" path="stubs" resizable></vaadin-grid-column>
                <vaadin-grid-column header="REST client" ${columnBodyRenderer(this._clientRenderer, [])} resizable></vaadin-grid-column>
                <vaadin-grid-column header="Problems" ${columnBodyRenderer(this._problemsRenderer, [])} resizable></vaadin-grid-column>
            </vaadin-grid>`;
    }

    _clientRenderer(spec) {
        return spec.client
            ? html`${spec.client.replace(/^Moqu: /, '')}`
            : html`<span class="muted">no generated client</span>`;
    }

    _problemsRenderer(spec) {
        if (spec.error) {
            return html`<span class="problem">${spec.error}</span>`;
        }
        return html`${spec.warnings.map(w => html`<div>${w}</div>`)}`;
    }
}

customElements.define('qwc-moqu', QwcMoqu);
