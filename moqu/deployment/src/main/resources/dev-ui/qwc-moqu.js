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
        _specKey: {state: true},
        _tab: {state: true},
        _revision: {state: true}
    };

    constructor() {
        super();
        this._tab = 0;
        this._revision = 0;
    }

    connectedCallback() {
        super.connectedCallback();
        this._refresh();
    }

    /** Reloads the status and tells the tabs to reload; retries while dev mode restarts. */
    _refresh(attempts = 1) {
        return this.jsonRpc.getStatus().then(response => {
            this._status = response.result;
            const keys = this._status.specs.map(s => s.configKey);
            if (!keys.includes(this._specKey)) {
                this._specKey = keys[0];
            }
            this._revision++;
        }).catch(() => {
            if (attempts > 1) {
                setTimeout(() => this._refresh(attempts - 1), 1000);
            }
        });
    }

    _onTabChanged(tab) {
        this._tab = tab;
        this._refresh();
    }

    _onSaved() {
        // The save restarts the application; wait for it, then reload everything.
        setTimeout(() => this._refresh(10), 1500);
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
        const spec = this._status.specs.find(s => s.configKey === this._specKey);
        const configKey = spec.configKey;
        return html`
            <div class="header">
                <vaadin-select
                    .value="${this._specKey}"
                    @value-changed="${e => this._specKey = e.detail.value}"
                    ${selectRenderer(() => this._specItems(), [this._status])}>
                </vaadin-select>
                ${clientBadge(spec)} ${problemsBadge(spec)}
                <span class="url">${this._status.url}/${configKey}</span>
            </div>
            <vaadin-tabsheet theme="minimal" @selected-changed="${e => this._onTabChanged(e.detail.value)}">
                <vaadin-tabs slot="tabs">
                    <vaadin-tab id="endpoints-tab">Endpoints</vaadin-tab>
                    <vaadin-tab id="contract-tab">Contract</vaadin-tab>
                    <vaadin-tab id="log-tab">Call log</vaadin-tab>
                </vaadin-tabs>
                <div tab="endpoints-tab">
                    <qwc-moqu-endpoints .jsonRpc="${this.jsonRpc}" .configKey="${configKey}"
                        .baseUrl="${this._status.url}" .revision="${this._revision}"></qwc-moqu-endpoints>
                </div>
                <div tab="contract-tab">
                    <qwc-moqu-contract .jsonRpc="${this.jsonRpc}" .configKey="${configKey}"
                        @moqu-saved="${this._onSaved}"></qwc-moqu-contract>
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
                    <vaadin-item value="${spec.configKey}" label="${spec.id}">
                        <span class="item">${spec.id} ${clientBadge(spec)} ${problemsBadge(spec)}</span>
                    </vaadin-item>`)}
            </vaadin-list-box>`;
    }

}

customElements.define('qwc-moqu', QwcMoqu);
