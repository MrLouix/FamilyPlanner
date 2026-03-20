# 📐 FamilyPlanner Compose Guidelines

**Version :** 1.0  
**Date :** 2026-03-19  
**Applicable à :** `app/src/main/java/com/familyplanner/ui/`

---

## 🎯 Introduction

Ce document établit les conventions et bonnes pratiques pour développer des écrans Compose cohérents et accessibles dans FamilyPlanner.

**Principes fondamentaux :**
- ✅ **Material 3** — Respecter les specs Material 3 de Google
- ✅ **Accessibilité** — Tailles min 48.dp, contrastes suffisants
- ✅ **Cohérence** — Spacing/padding/colors uniformes
- ✅ **Documentation** — Commenter les Surfaces/Scaffolds

---

## 📦 Importer les constantes Dimensions

Tous les nouveaux fichiers Compose doivent importer et utiliser `Dimensions.kt` :

```kotlin
import com.familyplanner.ui.theme.Spacing
import com.familyplanner.ui.theme.Padding
import com.familyplanner.ui.theme.MinSize
import com.familyplanner.ui.theme.CornerRadius
import com.familyplanner.ui.theme.Elevation
import com.familyplanner.ui.theme.IconSize
```

---

## 🎨 Spacing — Arrangement.spacedBy()

### Utiliser les valeurs prédéfinies

**❌ Mauvais (hardcodé) :**
```kotlin
Column(verticalArrangement = Arrangement.spacedBy(15.dp))  // Non standard
Row(horizontalArrangement = Arrangement.spacedBy(7.dp))    // Arbitraire
```

**✅ Bon (constants) :**
```kotlin
Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg))    // 16.dp
Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md))     // 12.dp
```

### Référence spacing

| Cas d'usage | Constante | Valeur | Exemples |
|-------------|-----------|--------|----------|
| **Très compact** | `Spacing.xs` | 4.dp | Badges, overflow, items serrés |
| **Compact** | `Spacing.sm` | 8.dp | Grilles, items listscompactes |
| **Moyen** | `Spacing.md` | 12.dp | Catégories, sous-sections |
| **Standard Material 3** | `Spacing.lg` | 16.dp | **Défaut pour sections** |
| **Large** | `Spacing.xl` | 20.dp | Padding horizontal, sauts majeures |
| **Extra-large** | `Spacing.xxl` | 24.dp | Transitions majeures |

---

## 📏 Padding — Modifier.padding()

### Contenu écran standard

```kotlin
Column(
    modifier = Modifier
        .fillMaxWidth()
        .padding(
            horizontal = Padding.horizontalStandard,  // 20.dp
            vertical = Padding.verticalStandard        // 16.dp
        ),
    verticalArrangement = Arrangement.spacedBy(Spacing.lg)  // 16.dp
)
```

### Intérieur Surface/Card

```kotlin
Surface(shape = MaterialTheme.shapes.medium) {
    Column(modifier = Modifier.padding(Padding.innerSurface)) {  // 16.dp all
        // Contenu
    }
}
```

### Bottom sheets

```kotlin
ModalBottomSheet(...) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = Padding.horizontalStandard,  // 20.dp
                vertical = Padding.verticalStandard        // 16.dp
            )
    )
}
```

---

## 👆 Tailles cliquables — Material 3 minTouchTarget

### Règle : >= 48×48.dp

**Tous les boutons et éléments cliquables doivent avoir une hauteur/taille min de 48.dp.**

#### Button

```kotlin
// ✅ Correct
Button(
    onClick = { ... },
    modifier = Modifier
        .fillMaxWidth()
        .height(MinSize.touchTarget)  // 48.dp
)

// ❌ Mauvais
Button(
    onClick = { ... },
    modifier = Modifier.fillMaxWidth()  // Pas de hauteur = 36.dp par défaut
)
```

#### IconButton

```kotlin
// ✅ Correct — Material 3 default 48.dp
IconButton(onClick = { ... }) {
    Icon(...)
}

// ✅ Aussi correct — taille explicite
IconButton(
    onClick = { ... },
    modifier = Modifier.size(MinSize.iconButton)  // 48.dp
)
```

#### OutlinedButton

```kotlin
// ✅ Correct
OutlinedButton(
    onClick = { ... },
    modifier = Modifier
        .fillMaxWidth()
        .height(MinSize.touchTarget),  // 48.dp
    contentPadding = PaddingValues(8.dp)
)
```

#### FilterChip / InputChip

```kotlin
// ✅ Correct — Material 3 default ~48.dp
FilterChip(
    selected = true,
    onClick = { ... },
    label = { Text("Option") }
)
// Material 3 handles min size automatically
```

#### Surface cliquable

```kotlin
// ✅ Correct — size min garantie
Surface(
    modifier = Modifier
        .clickable { ... }
        .size(MinSize.clickableSurface),  // 48.dp
    shape = MaterialTheme.shapes.small
)
```

#### DayCell (cas spécial grille)

```kotlin
// ✅ Correct — grille 7 colonnes avec padding 8.dp
// Min size ≈ 48.dp si width = 48dp (48/7 = ~6.8dp) = pas bon
// Solution : grille responsive ou padding parent

LazyVerticalGrid(
    columns = GridCells.Fixed(7),
    modifier = Modifier
        .fillMaxWidth()
        .padding(Spacing.sm),  // 8.dp
    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)  // 8.dp
) {
    items(...) { day ->
        // Cell inside grille aura min size >= 40-50dp selon écran
        Surface(
            modifier = Modifier.aspectRatio(1f).clickable { ... }
        )
    }
}
```

---

## 🎨 Couleurs — MaterialTheme.colorScheme

### JAMAIS de couleurs hardcodées

**❌ Mauvais :**
```kotlin
Text(
    text = "Titre",
    color = Color(0xFF1565C0)  // Hardcodé ❌
)

Box(
    modifier = Modifier.background(Color.Red)  // Hardcodé ❌
)
```

**✅ Bon :**
```kotlin
Text(
    text = "Titre",
    color = MaterialTheme.colorScheme.primary
)

Box(
    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
)
```

### Palette Material 3

```
Contenu (Textes, Icons) :
- primary        → Accents, titres, highlights
- onPrimary      → Texte sur fond primary
- secondary      → Couleur secondaire (moins fréquent)
- onSecondary    → Texte sur fond secondary
- error          → Erreurs, suppressions
- onError        → Texte sur fond error
- onBackground   → Texte principal
- onSurface      → Texte sur fond surface
- onSurfaceVariant → Texte secondaire

Fonds (Surfaces) :
- background     → Fond écran principal
- surface        → Cards, surfaces élevées
- surfaceVariant → Fonds légers (hover states)
- primaryContainer   → Container highlight (ex. badges)
- errorContainer     → Container erreur
- secondaryContainer → Container secondaire
```

### Exemple complet écran

```kotlin
Scaffold(
    topBar = {
        TopAppBar(
            title = { Text("Titre", style = MaterialTheme.typography.titleMedium) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primary,
                titleContentColor = MaterialTheme.colorScheme.onPrimary
            )
        )
    }
) { paddingValues ->
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(paddingValues)
    ) {
        Column(
            modifier = Modifier.padding(Padding.horizontalStandard),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            // Texte principal
            Text(
                text = "Contenu",
                color = MaterialTheme.colorScheme.onBackground
            )

            // Surface secondaire
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Text(
                    text = "Dans surface",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Padding.innerSurface)
                )
            }

            // Bouton erreur
            Button(
                onClick = { ... },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Supprimer")
            }
        }
    }
}
```

---

## 📝 Typography — MaterialTheme.typography

### JAMAIS de tailles hardcodées

**❌ Mauvais :**
```kotlin
Text("Titre", fontSize = 20.sp, fontWeight = FontWeight.Bold)  // ❌
```

**✅ Bon :**
```kotlin
Text("Titre", style = MaterialTheme.typography.titleMedium)  // ✅
Text(
    "Titre Custom",
    style = MaterialTheme.typography.titleMedium.copy(
        fontWeight = FontWeight.ExtraBold,  // Override justifié
        fontStyle = FontStyle.Italic         // Si vraiment nécessaire
    )
)
```

### Palette Material 3 Material3

```
Display Level (très gros) :
- displayLarge  → 57.sp — Headlines ultra-grands
- displayMedium → 45.sp — Display secondaire
- displaySmall  → 36.sp — Variante display

Headline Level (titres) :
- headlineLarge    → 32.sp — Titre page
- headlineMedium   → 28.sp — Sous-titre page
- headlineSmall    → 24.sp — Titres sections

Title Level (petits titres) :
- titleLarge   → 22.sp — Card titles
- titleMedium  → 16.sp — **Standard Toolbar**
- titleSmall   → 14.sp — Subtitle

Body Level (texte) :
- bodyLarge    → 16.sp — Paragraphes longs
- bodyMedium   → 14.sp — **Texte standard**
- bodySmall    → 12.sp — Texte secondaire

Label Level (labels) :
- labelLarge   → 14.sp — Boutons, labels
- labelMedium  → 12.sp — Chips, badges
- labelSmall   → 11.sp — Très petits textes
```

### Exemples d'usage

```kotlin
Text("Page Title", style = MaterialTheme.typography.headlineLarge)
Text("Section Title", style = MaterialTheme.typography.titleLarge)
Text("Description", style = MaterialTheme.typography.bodyMedium)
Text("Caption", style = MaterialTheme.typography.labelSmall)

// Button
Button(...) {
    Text("Action", style = MaterialTheme.typography.labelLarge)
}

// Card Title
Card {
    Text("Card Title", style = MaterialTheme.typography.titleMedium)
}
```

---

## 🏗️ Structure écrans — Scaffold vs Surface

### Écran principal → Utilisez **Scaffold**

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyScreen() {
    // Scaffold Material 3 — structure complète
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mon Écran") },
                navigationIcon = { ... }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        // Contenu avec padding pour TopAppBar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(Padding.horizontalStandard)
        )
    }
}
```

### Bottom sheet → Utilisez **ModalBottomSheet**

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyBottomSheet() {
    ModalBottomSheet(
        onDismissRequest = { ... },
        sheetState = sheetState
    ) {
        // Column direct, padding standard
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = Padding.horizontalStandard,
                    vertical = Padding.verticalStandard
                )
        )
    }
}
```

### Contenu imbriqué → Utilisez **Surface**

```kotlin
// En-tête coloré
Surface(
    color = MaterialTheme.colorScheme.primaryContainer,
    shape = MaterialTheme.shapes.medium
) {
    Column(modifier = Modifier.padding(Padding.innerSurface)) {
        // Contenu
    }
}

// Card
Card {
    Text("Inside Card", modifier = Modifier.padding(Padding.innerSurface))
}
```

---

## 📋 Checklist pour tout composant nouveau

### Avant de commit

- [ ] Tous les `Text()` utilisent `MaterialTheme.typography.*`
- [ ] Toutes les couleurs utilisent `MaterialTheme.colorScheme.*`
- [ ] Spacing utilise constantes `Spacing.*`
- [ ] Padding utilise constantes `Padding.*`
- [ ] Boutons et cliquables >= 48.dp hauteur
- [ ] Scaffold/Surface/ModalBottomSheet commentés
- [ ] Pas de valeurs hardcodées (couleur, taille, spacing)
- [ ] Code formaté (ktlint compatible)
- [ ] Pas de warnings Compose

### Tests à passer

- [ ] Affichage correct sur phone (411.dp width)
- [ ] Affichage correct sur tablet (600+ dp width)
- [ ] Dark mode fonctionne
- [ ] Accessibilité : zoom 150% OK
- [ ] Accessibilité : lecteur écran navigable

---

## 🔍 Exemples complets

### Exemple 1 : Simple List Item

```kotlin
// ✅ Bon pattern
@Composable
fun ListItemCard(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Padding.innerSurface),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(IconSize.standard),
                tint = MaterialTheme.colorScheme.primary
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                contentDescription = null,
                modifier = Modifier.size(IconSize.small),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
```

### Exemple 2 : Form Section

```kotlin
// ✅ Bon pattern
@Composable
fun FormScreen() {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Formulaire") }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(
                    horizontal = Padding.horizontalStandard,
                    vertical = Padding.verticalStandard
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            // Section titre
            Text(
                text = "Section 1",
                style = MaterialTheme.typography.titleLarge
            )

            // Section contenu
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier.padding(Padding.innerSurface),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    Text("Contenu section", style = MaterialTheme.typography.bodyMedium)
                    TextField(...)
                }
            }

            // Bouton d'action
            Button(
                onClick = { ... },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MinSize.touchTarget)
            ) {
                Text("Valider", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
```

---

## ⚠️ Pièges courants

### ❌ Spacing inconsistant

```kotlin
// Mauvais mélange de valeurs
Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Item1()
    Spacer(modifier = Modifier.height(20.dp))  // ← Inconsistant
    Item2()
}

// Bon : utiliser constantes cohérentes
Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
    Item1()
    Item2()
}
```

### ❌ Couleurs hardcodées

```kotlin
// Mauvais
Box(modifier = Modifier.background(Color(0xFF1565C0)))
Text(text = "Erreur", color = Color.Red)

// Bon
Box(modifier = Modifier.background(MaterialTheme.colorScheme.primary))
Text(text = "Erreur", color = MaterialTheme.colorScheme.error)
```

### ❌ Buttons sans taille min

```kotlin
// Mauvais — peut être < 48dp
Button(onClick = { ... }) { Text("OK") }

// Bon
Button(
    onClick = { ... },
    modifier = Modifier.height(MinSize.touchTarget)
) { Text("OK") }
```

### ❌ FontSize hardcodée

```kotlin
// Mauvais
Text("Titre", fontSize = 20.sp)

// Bon
Text("Titre", style = MaterialTheme.typography.titleMedium)
```

---

## 📞 Support et questions

Si tu as des questions sur les guidelines :
1. Consulte ce document
2. Regarde les fichiers déjà corrigés (`AuthScreen.kt`, `AdminScreen.kt`)
3. Utilise `Dimensions.kt` comme référence

---

**Bonne chance ! 🚀**
