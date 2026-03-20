# 🚀 Quick Reference — FamilyPlanner Compose UI/UX

**Utilisation rapide des standards établis.**

---

## 📦 Imports standards

```kotlin
import com.familyplanner.ui.theme.Spacing
import com.familyplanner.ui.theme.Padding
import com.familyplanner.ui.theme.MinSize

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
```

---

## ✂️ Snippets courants

### Column avec spacing standard

```kotlin
Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(Spacing.lg)  // 16.dp
) { ... }
```

### Padding contenu écran

```kotlin
Column(
    modifier = Modifier.padding(
        horizontal = Padding.horizontalStandard,  // 20.dp
        vertical = Padding.verticalStandard        // 16.dp
    )
) { ... }
```

### Button avec hauteur min

```kotlin
Button(
    onClick = { ... },
    modifier = Modifier
        .fillMaxWidth()
        .height(MinSize.touchTarget)  // 48.dp
) { Text("Action") }
```

### Text avec style Material 3

```kotlin
// Titre
Text("Titre", style = MaterialTheme.typography.titleMedium)

// Contenu
Text("Texte", style = MaterialTheme.typography.bodyMedium)

// Petit texte
Text("Légende", style = MaterialTheme.typography.labelSmall)
```

### Surface standard

```kotlin
Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surfaceVariant,
    shape = MaterialTheme.shapes.medium
) {
    Column(modifier = Modifier.padding(Padding.innerSurface)) {
        // Contenu
    }
}
```

### Scaffold écran

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyScreen() {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Titre") },
                navigationIcon = { ... }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(Padding.horizontalStandard)
        )
    }
}
```

### Bottom Sheet

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
ModalBottomSheet(
    onDismissRequest = { ... }
) {
    Column(
        modifier = Modifier.padding(
            horizontal = Padding.horizontalStandard,
            vertical = Padding.verticalStandard
        )
    )
}
```

---

## 🎨 Couleurs courants

```kotlin
// Primary (accent principal)
color = MaterialTheme.colorScheme.primary
color = MaterialTheme.colorScheme.onPrimary

// Surface (cards, backgrounds)
color = MaterialTheme.colorScheme.surface
color = MaterialTheme.colorScheme.surfaceVariant

// Texte
color = MaterialTheme.colorScheme.onBackground  // Principal
color = MaterialTheme.colorScheme.onSurface     // Sur fond
color = MaterialTheme.colorScheme.onSurfaceVariant  // Secondaire

// États
color = MaterialTheme.colorScheme.error
color = MaterialTheme.colorScheme.secondary
```

---

## 📏 Espacements

| Constant | Value | Cas |
|----------|-------|-----|
| `Spacing.xs` | 4.dp | Badges, très compact |
| `Spacing.sm` | 8.dp | Grilles, items compacts |
| `Spacing.md` | 12.dp | Catégories, sections |
| `Spacing.lg` | 16.dp | ⭐ **Par défaut** |
| `Spacing.xl` | 20.dp | Padding horizontal |
| `Spacing.xxl` | 24.dp | Transitions majeures |

---

## ⚠️ À ÉVITER

### ❌ Hardcoder spacing

```kotlin
// MAUVAIS
Column(verticalArrangement = Arrangement.spacedBy(15.dp))

// BON
Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg))
```

### ❌ Hardcoder couleur

```kotlin
// MAUVAIS
Text("Titre", color = Color.Blue)

// BON
Text("Titre", color = MaterialTheme.colorScheme.primary)
```

### ❌ Hardcoder fontSize

```kotlin
// MAUVAIS
Text("Titre", fontSize = 20.sp, fontWeight = FontWeight.Bold)

// BON
Text("Titre", style = MaterialTheme.typography.titleMedium)
```

### ❌ Button sans taille min

```kotlin
// MAUVAIS
Button(onClick = { ... }) { Text("OK") }  // Peut être < 48dp

// BON
Button(
    onClick = { ... },
    modifier = Modifier.height(MinSize.touchTarget)
) { Text("OK") }
```

---

## ✅ Checklist minimal

Avant chaque commit :

- [ ] Spacing utilise `Spacing.*`
- [ ] Padding utilise `Padding.*`
- [ ] Couleurs utilisent `MaterialTheme.colorScheme.*`
- [ ] Typography utilise `MaterialTheme.typography.*`
- [ ] Boutons/cliquables >= 48.dp
- [ ] Surface/Scaffold commentés
- [ ] Pas de magic numbers

---

## 📚 En cas de doute

Consulter dans cet ordre :
1. **COMPOSE_GUIDELINES.md** (guide complet)
2. **Fichiers existants** (`AdminScreen.kt`, `AuthScreen.kt`)
3. **Dimensions.kt** (constantes disponibles)

---

**Tu es prêt ! 🚀**
