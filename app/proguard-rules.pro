# Keep SwipeClean data classes & AndroidX RecyclerView/DynamicAnimation smooth
-keepclassmembers class * extends android.view.View {
    void set*(***);
    *** get*();
}
