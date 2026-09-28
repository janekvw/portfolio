<script setup>
import { RouterLink } from 'vue-router'
</script>

<template>
  <main class="section">
    <div class="container is-max-desktop">
      <h1 class="title is-2">Page not found</h1>
      <p class="mb-5">There isn't a page at this address.</p>
      <RouterLink to="/" class="button is-primary">Back to home</RouterLink>
    </div>
  </main>
</template>
