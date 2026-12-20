<div align="center">

<img src="docs/icon.svg" alt="" width="96">

# Hibernate N+1 Detector

**Fait échouer un test JUnit quand Hibernate lance la même requête en boucle, et montre la ligne de code responsable.**

[Installation](#installation) · [Utilisation](#utilisation) · [Réglages](#réglages) · [Limites](#limites)

[![build](https://github.com/mazy06/hibernate-n-plus-one-detector/actions/workflows/build.yml/badge.svg)](https://github.com/mazy06/hibernate-n-plus-one-detector/actions/workflows/build.yml)
[![version](https://img.shields.io/github/v/release/mazy06/hibernate-n-plus-one-detector?label=version)](https://github.com/mazy06/hibernate-n-plus-one-detector/releases/latest)
![Java 17+](https://img.shields.io/badge/Java-17%2B-orange)
![Hibernate 5 · 6 · 7](https://img.shields.io/badge/Hibernate-5%20%C2%B7%206%20%C2%B7%207-59666C)
![JUnit 5](https://img.shields.io/badge/JUnit-5-25A162)
[![Licence MIT](https://img.shields.io/badge/licence-MIT-lightgrey)](LICENSE)

[Application de bureau](https://github.com/mazy06/hibernate-n-plus-one-detector/releases/tag/desktop-1.0.0) · [Code signing policy](CODE_SIGNING.md)

</div>

## Pourquoi

Tu charges 100 commandes, puis tu lis les lignes de chacune : Hibernate lance 101 requêtes. Avec trois commandes dans un test, rien ne se voit. En production, la page met dix secondes.

```java
@SpringBootTest
@DetectNPlusOne
class LibraryTest {
    @Test
    void slow() {
        library.countBooks();
    }
}
```

```text
N+1 détecté : 1 requête répétée sur 5 exécutées

4 fois : Collection chargée à chaque tour de boucle
  Code     : Library.countBooks (Library.java:18)
  Requête  : select b1_0.author_id,b1_0.id from book b1_0 where b1_0.author_id=?
  Solution : Charge la collection avec la requête principale : join fetch, @EntityGraph ou @BatchSize.
```

## Fonctionnalités

- **Rien à configurer** : la librairie se branche seule sur Hibernate, avec ou sans Spring Boot.
- **`JdbcTemplate` aussi** : avec Spring Boot, les requêtes de `JdbcTemplate`, `NamedParameterJdbcTemplate` et `JdbcClient` sont surveillées sans rien ajouter.
- **La cause est nommée** : collection chargée à la demande, association chargée à la demande, association `EAGER`, ou même appel répété par ton code.
- **Seul le test compte** : les requêtes de `@BeforeEach` et `@AfterEach` sont ignorées.
- **Aucune dépendance ajoutée** : elle utilise les versions de Hibernate et JUnit de ton projet.

## Installation

La librairie est distribuée par [JitPack](https://jitpack.io/#mazy06/hibernate-n-plus-one-detector), qui la construit à partir de ce dépôt. Avec Maven :

```xml
<repository>
  <id>jitpack</id>
  <url>https://jitpack.io</url>
</repository>

<dependency>
  <groupId>com.github.mazy06</groupId>
  <artifactId>hibernate-n-plus-one-detector</artifactId>
  <version>1.0.0</version>
  <scope>test</scope>
</dependency>
```

Avec Gradle :

```groovy
repositories { maven { url 'https://jitpack.io' } }
testImplementation 'com.github.mazy06:hibernate-n-plus-one-detector:1.0.0'
```

## Utilisation

**Sur une classe ou une méthode de test** : ajoute `@DetectNPlusOne`, comme dans l'exemple plus haut.

**Sur un bloc de code** :

```java
NPlusOne.assertNone(() -> library.countBooks());
```

**Sur tous les tests du projet** : crée `src/test/resources/junit-platform.properties`.

```properties
junit.jupiter.extensions.autodetection.enabled=true
nplusone.mode=report
nplusone.threshold=3
```

Commence avec `report`, qui affiche les problèmes sans faire échouer les tests, puis passe à `fail`.

## Réglages

| Réglage | Par défaut | Effet |
|---|---|---|
| `threshold` | 3 | Nombre d'exécutions à partir duquel une requête est signalée |
| `mode` | `FAIL` | `FAIL`, `REPORT` pour seulement afficher, `OFF` pour désactiver |
| `ignore` | aucun | Accepte les requêtes qui contiennent un de ces textes |
| `allThreads` | `false` | Surveille aussi les autres threads, pour un serveur lancé par le test |

```java
@DetectNPlusOne(threshold = 5, ignore = "from audit_log")
```

## Écrire un test qui voit le problème

- Crée **au moins trois** éléments parents. Avec un seul, il n'y a pas de boucle.
- Si le test est `@Transactional`, appelle `entityManager.flush()` puis `entityManager.clear()` après avoir créé les données. Sinon Hibernate les garde en mémoire et ne lance aucune requête.

## Limites

- Si ton projet a déjà son propre `StatementInspector`, il remplace celui de la librairie. Appelle alors `NPlusOne.record(sql)` depuis le tien.
- Dans un test partiel (`@JdbcTest`, `@DataJpaTest`), ajoute `@Import(NPlusOneJdbc.class)` pour surveiller `JdbcTemplate`. Sans Spring Boot, appelle `NPlusOneJdbc.watch(jdbcTemplate)`.
- Les requêtes de jOOQ et du JDBC écrit à la main ne sont pas vues.
- Avec `allThreads`, ne lance pas les tests en parallèle : leurs requêtes se mélangeraient.
- Testé avec Hibernate 5.6, 6.6 et 7.1, JUnit 5.11 et Spring Boot 3.4.

## Développement

```bash
mvn test
mvn test -Phibernate5
mvn test -Phibernate7
```

## Licence

[MIT](LICENSE)
