package dagger.hilt.android.lifecycle

/**
 * Remplace l'annotation Hilt (Android uniquement) pour compiler les ViewModels partagés. Sur le
 * bureau, ils sont construits par [com.familyplanner.desktop.DesktopAppGraph]. Conservée à
 * l'exécution : un test vérifie que chaque ViewModel annoté y est bien déclaré.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class HiltViewModel
