import {LitElement, html, css} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {columnBodyRenderer, gridRowDetailsRenderer} from '@vaadin/grid/lit.js';
import '@vaadin/button';
import '@vaadin/checkbox';
import '@vaadin/grid';
import {NAMESPACE, methodLabel, statusBadge} from './moqu-badges.js';

const POLL_MILLIS = 2000;

/**
 * The requests the mock received, with the stub that answered or the closest one.
 */
export class QwcMoquLog extends LitElement {

    jsonRpc = new JsonRpc(NAMESPACE);

    static styles = css`
        :host {
            display: flex;
            flex-direction: column;
            height: 100%;
            gap: var(--lumo-space-s);
        }
        .toolbar {
            display: flex;
            gap: var(--lumo-space-m);
            align-items: center;
        }
        vaadin-grid {
            flex: none;
        }
        .mono {
            font-family: var(--lumo-font-family-monospace, monospace);
            font-size: var(--lumo-font-size-s);
        }
        .miss {
            color: var(--lumo-error-text-color);
        }
        .details {
            padding: var(--lumo-space-xs) var(--lumo-space-l);
            font-size: var(--lumo-font-size-s);
        }
        .details div {
            padding: 2px 0;
        }
        .method {
            display: inline-block;
            min-width: 4.5em;
            font-weight: 600;
        }
        .method-get { color: var(--lumo-success-text-color); }
        .method-put, .method-patch { color: var(--lumo-primary-text-color); }
        .method-delete { color: var(--lumo-error-text-color); }
        .muted {
            color: var(--lumo-secondary-text-color);
        }
    `;

    static properties = {
        configKey: {},
        active: {type: Boolean},
        _calls: {state: true},
        _thisSpecOnly: {state: true}
    };

    constructor() {
        super();
        this._calls = [];
        this._thisSpecOnly = true;
    }

    updated(changed) {
        if (changed.has('active')) {
            this.active ? this._start() : this._stop();
        }
    }

    disconnectedCallback() {
        this._stop();
        super.disconnectedCallback();
    }

    _start() {
        this._stop();
        this._load();
        this._timer = setInterval(() => this._load(), POLL_MILLIS);
    }

    _stop() {
        if (this._timer) {
            clearInterval(this._timer);
            this._timer = null;
        }
    }

    _load() {
        this.jsonRpc.getCalls().then(response => this._calls = response.result).catch(() => {
            // The application may be restarting; the next poll retries.
        });
    }

    render() {
        const prefix = `/${this.configKey}/`;
        const calls = this._thisSpecOnly ? this._calls.filter(c => c.url.startsWith(prefix)) : this._calls;
        return html`
            <div class="toolbar">
                <vaadin-checkbox label="This spec only" .checked="${this._thisSpecOnly}"
                    @checked-changed="${e => this._thisSpecOnly = e.detail.value}"></vaadin-checkbox>
                <vaadin-button theme="tertiary" @click="${this._clear}">Clear</vaadin-button>
                <span class="muted">Updates every 2 seconds</span>
            </div>
            <vaadin-grid .items="${calls}" theme="no-border row-stripes" all-rows-visible
                .detailsOpenedItems="${calls.filter(c => c.nearMiss)}"
                ${gridRowDetailsRenderer(call => this._renderDetails(call), [])}>
                <vaadin-grid-column header="Time" path="time" auto-width flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column header="Request" ${columnBodyRenderer(c => html`<span class="mono">${methodLabel(c.method)}${c.url}</span>`, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Status" auto-width flex-grow="0" ${columnBodyRenderer(c => statusBadge(c.status), [])}></vaadin-grid-column>
                <vaadin-grid-column header="Answered by" ${columnBodyRenderer(c => this._renderAnsweredBy(c), [])}></vaadin-grid-column>
            </vaadin-grid>`;
    }

    _renderAnsweredBy(call) {
        if (call.example) {
            return html`${call.spec} · <b>${call.example}</b>`;
        }
        const title = call.nearMiss ? `Closest stub: ${call.nearMiss.stub}` : 'No stub is close to this request';
        return html`<qui-badge small pill level="error" title="${title}"><span>no stub</span></qui-badge>`;
    }

    _renderDetails(call) {
        if (!call.nearMiss) {
            return html``;
        }
        return html`
            <div class="details">
                <div>Closest stub: <span class="mono">${call.nearMiss.stub}</span></div>
                ${call.nearMiss.mismatches.map(m => html`
                    <div>✕ ${m.attribute}: expected <span class="mono">${m.expected}</span>, got <span class="mono">${m.actual}</span></div>`)}
            </div>`;
    }

    _clear() {
        this.jsonRpc.clearCalls().then(() => this._calls = []);
    }
}

customElements.define('qwc-moqu-log', QwcMoquLog);
