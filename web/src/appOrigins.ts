export function appOrigins(host: string, packages: readonly string[]): string[] {
  return packages.map((name) => `android-app://${host}/${name}`);
}
