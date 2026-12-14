import {LitElement, html, css} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {live} from 'lit/directives/live.js';
import {notifier} from 'notifier';
import '@vaadin/button';
import 'qui-themed-code-block';
import {NAMESPACE, errorMessage} from './moqu-badges.js';

/**
 * Edits the spec source file. Saving reloads the mock.
 */
export class QwcMoquContract extends LitElement {

    jsonRpc = new JsonRpc(NAMESPACE);

    static styles = css`
        :host {
            display: flex;
            flex-direction: column;
            height: 100%;
            gap: var(--lumo-space-s);
        }
        .file {
            font-family: var(--lumo-font-family-monospace, monospace);
            font-size: var(--lumo-font-size-s);
            color: var(--lumo-secondary-text-color);
        }
        .editor {
            flex: 1;
            min-height: 0;
            overflow: auto;
        }
        .actions {
            display: flex;
            gap: var(--lumo-space-s);
            align-items: center;
            flex-wrap: wrap;
        }
        .error {
            color: var(--lumo-error-text-color);
            font-size: var(--lumo-font-size-s);
        }
        .ok {
            color: var(--lumo-success-text-color);
            font-size: var(--lumo-font-size-s);
        }
    `;

    static properties = {
        configKey: {},
        _source: {state: true},
        _value: {state: true},
        _validation: {state: true},
        _confirm: {state: true}
    };

    updated(changed) {
        if (changed.has('configKey') && this.configKey) {
            this._load();
        }
    }

    _load() {
        this._validation = null;
        this._confirm = false;
        this.jsonRpc.getSource({configKey: this.configKey}).then(response => {
            this._source = response.result;
            this._value = this._source.content;
        }).catch(e => notifier.showErrorMessage(errorMessage(e, 'Cannot load the spec')));
    }

    render() {
        if (!this._source) {
            return html``;
        }
        const dirty = this._value !== this._source.content;
        return html`
            <div class="file">${this._source.path}${this._source.usedByClient ? ' · Also used to generate the REST client.' : ''}</div>
            <div class="editor">
                <qui-themed-code-block editable showLineNumbers
                    mode="${this._source.path.endsWith('.json') ? 'json' : 'yaml'}"
                    .content="${live(this._source.content)}"
                    @value-changed="${e => this._onEdit(e.detail.value)}"></qui-themed-code-block>
            </div>
            <div class="actions">
                <vaadin-button @click="${this._validate}">Validate</vaadin-button>
                <vaadin-button theme="primary" ?disabled="${!dirty}" @click="${() => this._save(false)}">Save</vaadin-button>
                <vaadin-button theme="tertiary" ?disabled="${!dirty}" @click="${this._load}">Discard</vaadin-button>
                ${this._renderValidation()}
            </div>`;
    }

    _renderValidation() {
        if (!this._validation) {
            return '';
        }
        if (this._validation.valid) {
            return html`<span class="ok">✓ Valid</span>`;
        }
        return html`
            <span class="error">✕ ${this._validation.error}</span>
            ${this._confirm ? html`
                <vaadin-button theme="error" @click="${() => this._save(true)}">Save anyway</vaadin-button>` : ''}`;
    }

    _onEdit(value) {
        this._value = value;
        this._validation = null;
        this._confirm = false;
    }

    _validate() {
        this.jsonRpc.validate({content: this._value})
            .then(response => this._validation = response.result)
            .catch(e => notifier.showErrorMessage(errorMessage(e, 'Validation failed')));
    }

    _save(force) {
        this.jsonRpc.save({configKey: this.configKey, content: this._value, force: String(force)}).then(response => {
            const validation = response.result;
            if (validation.valid || force) {
                this._source = {...this._source, content: this._value};
                this._validation = null;
                this._confirm = false;
                notifier.showSuccessMessage('Saved. The mock reloads in a moment.');
                this.dispatchEvent(new CustomEvent('moqu-saved', {bubbles: true, composed: true}));
            } else {
                this._validation = validation;
                this._confirm = true;
            }
        }).catch(e => notifier.showErrorMessage(errorMessage(e, 'Save failed')));
    }
}

customElements.define('qwc-moqu-contract', QwcMoquContract);
