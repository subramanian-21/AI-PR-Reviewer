/** Base URL of the Spring Boot API. The client is deployed separately, so this is set per environment. */
export const API_URL: string = (import.meta.env.VITE_API_URL ?? 'http://localhost:8080').replace(/\/+$/, '');
