import {html} from 'lit';
import '@qomponent/qui-badge';

/** The Dev UI namespace of this extension, for components that are not the page itself. */
export const NAMESPACE = 'quarkus-openapi-generator-moqu-wiremock';

const CLIENT_BADGES = {
    WIRED: {label: 'mock', level: 'success'},
    USER_URL: {label: 'own URL', level: 'contrast'},
    NO_STUBS: {label: 'no examples', level: 'warning'},
    PARSE_ERROR: {label: 'load error', level: 'error'},
    DISABLED: {label: 'disabled', level: 'contrast'}
};

/** A short badge for the REST client status; the full message is in the tooltip. */
export function clientBadge(spec) {
    const badge = CLIENT_BADGES[spec.clientState] || {label: 'no client', level: 'contrast'};
    const title = spec.client ? spec.client.replace(/^Moqu: /, '') : 'This spec does not generate a REST client';
    return html`<qui-badge small pill level="${badge.level}" title="${title}"><span>${badge.label}</span></qui-badge>`;
}

/** A short badge for errors and warnings, or nothing; the details are in the tooltip. */
export function problemsBadge(spec) {
    if (spec.error) {
        return html`<qui-badge small pill level="error" title="${spec.error}"><span>error</span></qui-badge>`;
    }
    const count = spec.warnings ? spec.warnings.length : 0;
    if (count === 0) {
        return html``;
    }
    return html`<qui-badge small pill level="warning" title="${spec.warnings.join('\n')}"><span>${count} warning${count > 1 ? 's' : ''}</span></qui-badge>`;
}

/** A status code badge. */
export function statusBadge(status) {
    const level = status >= 400 ? 'error' : status >= 300 || status < 200 ? 'contrast' : 'success';
    return html`<qui-badge small pill level="${level}"><span>${status}</span></qui-badge>`;
}

/** A colored HTTP method label. */
export function methodLabel(method) {
    return html`<span class="method method-${method.toLowerCase()}">${method}</span>`;
}

/** The useful part of a JSON-RPC error: "Method [x] failed: java.lang.FooException: Unknown spec" -> "Unknown spec". */
export function errorMessage(e, fallback) {
    const message = e && e.error && e.error.message;
    if (!message) {
        return fallback;
    }
    return message.replace(/^Method \[[^\]]*\] failed: /, '').replace(/^([a-zA-Z_$][\w$]*\.)+[\w$]*(Exception|Error): /, '');
}
