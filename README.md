# TP2 — Compréhension Logicielle

**Auteur :** Amayas TOUATI

## Objectif

Ce TP a pour objectif d'analyser le couplage entre classes d'une application Java, de produire un graphe pondéré de couplage puis d'identifier automatiquement les modules logiciels à l'aide d'un clustering hiérarchique agglomératif (liaison moyenne).

## Description des étapes implémentées

- Extraction du couplage inter-classes
  - Implémentation principale basée sur Spoon. Une version basée sur JDT (Eclipse) est également disponible.
  - Les appels internes (A == B) sont ignorés.
  - Les appels vers les bibliothèques `java.*` sont ignorés.

- Normalisation des poids
  - Les poids de chaque arête sont normalisés :
    poids(A,B) = nbAppels(A,B) / nbAppelsInterClasseTotal

- Clustering hiérarchique agglomératif
  - Méthode : average-link (liaison moyenne).
  - Construction d'un dendrogramme en enregistrant les étapes de fusion et les poids moyens.

- Extraction des modules
  - Découpage des clusters selon un seuil de couplage (CP) et la contrainte M/2 (nombre maximal de modules = ceil(M/2), M = nombre de classes analysées).
  - Valeur CP utilisée par défaut dans le pipeline : 0.05.

- Génération des fichiers de sortie
  - Fichiers DOT, CSV et TXT pour visualiser et examiner les résultats.


Compilation : `./gradlew build`

## Exécution

Depuis la racine du projet, lancer la commande suivante pour analyser un répertoire `src` contenant les sources Java :

- Sur Windows :

    .\gradlew.bat :evo-spoon-cli:run --args "src"

- Sur Linux / macOS :

    ./gradlew :evo-spoon-cli:run --args "src"

Remarques :
- Le paramètre `src` doit pointer vers le dossier racine des sources Java à analyser.
- Les fichiers de sortie sont écrits dans le dossier `out/` du répertoire courant.

## Fichiers générés

Après exécution, vous trouverez dans `out/` :

- out/coupling.csv        — liste des arêtes (classA,classB,weight normalisé)
- out/coupling.dot        — graphe de couplage au format DOT (labels et penwidth proportionnels au poids)
- out/modules.txt         — modules extraits et leurs classes
- out/dendrogram.dot      — visualisation DOT du dendrogramme

## Technologies

- Java 17
- Spoon (analyse statique des sources Java)
- Graphviz (visualisation DOT)
- Gradle (build & exécution)

