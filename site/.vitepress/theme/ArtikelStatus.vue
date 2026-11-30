<script setup lang="ts">
import { computed } from "vue";
import { useData } from "vitepress";
import { ARTIKELSTATUSSEN, isArtikelstatus } from "../artikelstatus";

const { frontmatter } = useData();
const status = computed(() => (isArtikelstatus(frontmatter.value.status) ? ARTIKELSTATUSSEN[frontmatter.value.status] : undefined));
</script>

<template>
  <p v-if="status" class="artikel-status" :class="`artikel-status-${frontmatter.status}`" role="note" :title="status.uitleg">
    <span class="artikel-status-label">{{ status.label }}</span>
    {{ status.uitleg }}
  </p>
</template>
