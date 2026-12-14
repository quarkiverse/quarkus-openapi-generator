import {html} from 'lit';

const CLIENT_BADGES = {
    WIRED: {label: 'mock', theme: 'success'},
    USER_URL: {label: 'own URL', theme: 'contrast'},
    NO_STUBS: {label: 'no examples', theme: 'warning'},
    PARSE_ERROR: {label: 'load error', theme: 'error'},
    DISABLED: {label: 'disabled', theme: 'contrast'}
};

/** A short badge for the REST client status; the full message is in the tooltip. */
export function clientBadge(spec) {
    const badge = CLIENT_BADGES[spec.clientState] || {label: 'no client', theme: 'contrast'};
    const title = spec.client ? spec.client.replace(/^Moqu: /, '') : 'This spec does not generate a REST client';
    return html`<span theme="badge ${badge.theme} pill" title="${title}">${badge.label}</span>`;
}

/** A short badge for errors and warnings, or nothing; the details are in the tooltip. */
export function problemsBadge(spec) {
    if (spec.error) {
        return html`<span theme="badge error pill" title="${spec.error}">error</span>`;
    }
    const count = spec.warnings ? spec.warnings.length : 0;
    if (count === 0) {
        return html``;
    }
    return html`<span theme="badge warning pill" title="${spec.warnings.join('\n')}">${count} warning${count > 1 ? 's' : ''}</span>`;
}

/** A status code badge. */
export function statusBadge(status) {
    const theme = status >= 500 ? 'error' : status >= 400 ? 'error' : status >= 300 ? 'contrast' : 'success';
    return html`<span theme="badge ${theme} pill">${status}</span>`;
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
