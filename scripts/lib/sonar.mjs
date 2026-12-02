// Gedeelde SonarCloud-gegevens van de nl-portal-projecten, voor scripts die de publieke API lezen.
export const SONAR_ORG = "pinkroccade";
export const SONAR_PROJECTS = ["pinkroccade_nl-portal-backend", "pinkroccade_nl-portal-frontend"];

// SONAR_TOKEN is optioneel: beide projecten zijn publiek leesbaar.
export function sonarHeaders() {
  const token = process.env.SONAR_TOKEN;
  return token ? { Authorization: `Bearer ${token}` } : {};
}
