import {LitElement, html, css} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {selectRenderer} from '@vaadin/select/lit.js';
import '@vaadin/select';
import '@vaadin/list-box';
import '@vaadin/item';
import '@vaadin/tabs';
import '@vaadin/tabsheet';
import '@vaadin/progress-bar';
import './qwc-moqu-endpoints.js';
import './qwc-moqu-contract.js';
import './qwc-moqu-log.js';
import {clientBadge, problemsBadge} from './moqu-badges.js';

/**
 * The Moqu console: pick a spec, then explore its endpoints, edit its contract, or watch the calls.
 */
export class QwcMoqu extends LitElement {

    jsonRpc = new JsonRpc(this);

    static styles = css`
        :host {
            display: flex;
            flex-direction: column;
            height: 100%;
            padding: 0 var(--lumo-space-m);
        }
        .header {
            display: flex;
            align-items: center;
            gap: var(--lumo-space-m);
            padding: var(--lumo-space-s) 0;
        }
        .header .url {
            margin-left: auto;
            font-family: var(--lumo-font-family-monospace, monospace);
            font-size: var(--lumo-font-size-s);
        }
        .item {
            display: flex;
            gap: var(--lumo-space-s);
            align-items: center;
        }
        .muted {
            color: var(--lumo-secondary-text-color);
            padding: var(--lumo-space-m) 0;
        }
        vaadin-tabsheet {
            flex: 1;
            min-height: 0;
        }
    `;

    static properties = {
        _status: {state: true},
        _specId: {state: true},
        _tab: {state: true}
    };

    constructor() {
        super();
        this._tab = 0;
    }

    connectedCallback() {
        super.connectedCallback();
        this._refresh();
    }

    _refresh() {
        this.jsonRpc.getStatus().then(response => {
            this._status = response.result;
            const ids = this._status.specs.map(s => s.id);
            if (!ids.includes(this._specId)) {
                this._specId = ids[0];
            }
        });
    }

    render() {
        if (!this._status) {
            return html`<vaadin-progress-bar indeterminate></vaadin-progress-bar>`;
        }
        if (!this._status.url) {
            return html`<div class="muted">Mock server not running. Set quarkus.openapi-generator.moqu.devservices.enabled=true to start it.</div>`;
        }
        if (this._status.specs.length === 0) {
            return html`<div class="muted">No specs found. Add an OpenAPI spec with examples to src/main/openapi or src/main/resources/openapi.</div>`;
        }
        const spec = this._status.specs.find(s => s.id === this._specId);
        const configKey = this._configKey(spec);
        return html`
            <div class="header">
                <vaadin-select
                    .value="${this._specId}"
                    @value-changed="${e => this._specId = e.detail.value}"
                    ${selectRenderer(() => this._specItems(), [this._status])}>
                </vaadin-select>
                ${clientBadge(spec)} ${problemsBadge(spec)}
                <span class="url">${this._status.url}/${configKey}</span>
            </div>
            <vaadin-tabsheet theme="minimal" @selected-changed="${e => this._tab = e.detail.value}">
                <vaadin-tabs slot="tabs">
                    <vaadin-tab id="endpoints-tab">Endpoints</vaadin-tab>
                    <vaadin-tab id="contract-tab">Contract</vaadin-tab>
                    <vaadin-tab id="log-tab">Call log</vaadin-tab>
                </vaadin-tabs>
                <div tab="endpoints-tab">
                    <qwc-moqu-endpoints .jsonRpc="${this.jsonRpc}" .specId="${this._specId}"
                        .baseUrl="${this._status.url}" .configKey="${configKey}"></qwc-moqu-endpoints>
                </div>
                <div tab="contract-tab">
                    <qwc-moqu-contract .jsonRpc="${this.jsonRpc}" .specId="${this._specId}"
                        @moqu-saved="${() => setTimeout(() => this._refresh(), 1500)}"></qwc-moqu-contract>
                </div>
                <div tab="log-tab">
                    <qwc-moqu-log .jsonRpc="${this.jsonRpc}" .configKey="${configKey}"
                        .active="${this._tab === 2}"></qwc-moqu-log>
                </div>
            </vaadin-tabsheet>`;
    }

    _specItems() {
        return html`
            <vaadin-list-box>
                ${this._status.specs.map(spec => html`
                    <vaadin-item value="${spec.id}" label="${spec.id}">
                        <span class="item">${spec.id} ${clientBadge(spec)} ${problemsBadge(spec)}</span>
                    </vaadin-item>`)}
            </vaadin-list-box>`;
    }

    _configKey(spec) {
        return spec.configKey;
    }
}

customElements.define('qwc-moqu', QwcMoqu);
