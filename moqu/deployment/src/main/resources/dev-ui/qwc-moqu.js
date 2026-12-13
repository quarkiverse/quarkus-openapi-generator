import {LitElement, html, css} from 'lit';
import {columnBodyRenderer} from '@vaadin/grid/lit.js';
import {mocks} from 'build-time-data';
import '@vaadin/grid';
import '@vaadin/vertical-layout';

/**
 * This component shows the Moqu mocks
 */
export class QwcMoqu extends LitElement {

    static styles = css`
        .arctable {
            height: 100%;
            padding-bottom: 10px;
        }

    `;

    static properties = {
        _mocks: {state: true}
    };

    constructor() {
        super();
        this._mocks = mocks;
    }

    render() {
        if (this._mocks) {
            return this._renderMockList();
        } else {
            return html`No mocks found`;
        }
    }

    _renderMockList() {
        return html`
            <vaadin-grid .items="${this._mocks}" class="arctable" theme="no-border">
                <vaadin-grid-column auto-width
                                    header="Name"
                                    ${columnBodyRenderer(this._nameRenderer, [])}
                                    resizable>
                </vaadin-grid-column>

                <vaadin-grid-column auto-width
                                    header="Stubs"
                                    path="stubs"
                                    resizable>
                </vaadin-grid-column>
            </vaadin-grid>`;
    }

    _nameRenderer(mock) {
        return html`
            <vaadin-vertical-layout>
                ${mock.name}
            </vaadin-vertical-layout>
        `;
    }
}

customElements.define('qwc-moqu', QwcMoqu);
