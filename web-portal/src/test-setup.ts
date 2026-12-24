import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';

afterEach(cleanup);

// jsdom has no modal dialogs
HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) { this.open = true; };

vi.mock('keycloak-js', () => ({ default: class { init = vi.fn(); updateToken = vi.fn(async () => true); login = vi.fn(); logout = vi.fn(); authenticated = true; token = 'test-token'; } }));
