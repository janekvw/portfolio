<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps({ daily: { type: Array, required: true } })
const { t, locale } = useI18n()
const selected = ref(0)
const buttons = []
const maximum = computed(() => Math.max(1, ...props.daily.map((day) => day.reads)))
const current = computed(() => props.daily[selected.value])
const middle = computed(() => (maximum.value % 2 === 0 ? maximum.value / 2 : ''))
watch(
  () => props.daily,
  (daily, previous) => {
    const selectedDate = previous?.[selected.value]?.day
    const retained = daily.findIndex((day) => day.day === selectedDate)
    if (retained >= 0) {
      selected.value = retained
      return
    }
    const lastRead = daily.findLastIndex((day) => day.reads > 0)
    selected.value = lastRead >= 0 ? lastRead : Math.max(0, daily.length - 1)
  },
  { immediate: true },
)
function date(value) {
  return new Intl.DateTimeFormat(locale.value, {
    month: 'short',
    day: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(`${value}T00:00:00Z`))
}
function move(event, index) {
  const next = {
    ArrowLeft: index - 1,
    ArrowRight: index + 1,
    Home: 0,
    End: props.daily.length - 1,
  }[event.key]
  if (next === undefined) return
  event.preventDefault()
  buttons[Math.max(0, Math.min(props.daily.length - 1, next))]?.focus()
}
</script>

<template>
  <div class="read-chart">
    <div class="chart-summary mb-5">
      <p v-if="current">
        <span>{{ date(current.day) }}</span
        ><strong>{{ t('analytics.reads', { count: current.reads }) }}</strong>
      </p>
      <span class="is-size-7">{{ t('analytics.chartHint') }}</span>
    </div>
    <div class="chart-plot" role="group" :aria-label="t('analytics.daily')">
      <div class="chart-axis" aria-hidden="true">
        <span>{{ maximum }}</span
        ><span>{{ middle || '' }}</span
        ><span>0</span>
      </div>
      <div class="chart-bars" :style="{ '--days': daily.length }">
        <button
          v-for="(day, index) in daily"
          :key="day.day"
          :ref="(element) => (buttons[index] = element)"
          type="button"
          class="chart-day"
          :class="{ 'is-selected': index === selected }"
          :tabindex="index === selected ? 0 : -1"
          :aria-label="`${date(day.day)}: ${t('analytics.reads', { count: day.reads })}`"
          @mouseenter="selected = index"
          @focus="selected = index"
          @click="selected = index"
          @keydown="move($event, index)"
        >
          <span
            class="chart-bar"
            :class="{ 'is-zero': day.reads === 0 }"
            :style="{ height: `${(day.reads / maximum) * 100}%` }"
            aria-hidden="true"
          ></span>
        </button>
      </div>
    </div>
    <div v-if="daily.length" class="chart-dates is-size-7" aria-hidden="true">
      <span>{{ date(daily[0].day) }}</span
      ><span>{{ date(daily[Math.floor((daily.length - 1) / 2)].day) }}</span
      ><span>{{ date(daily[daily.length - 1].day) }}</span>
    </div>
  </div>
</template>

<style scoped>
.chart-summary {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.75rem;
}
.chart-summary p {
  display: flex;
  align-items: baseline;
  gap: 1rem;
}
.chart-summary strong {
  color: var(--site-text);
  font-variant-numeric: tabular-nums;
}
.chart-plot {
  display: grid;
  grid-template-columns: 2rem minmax(0, 1fr);
  gap: 0.75rem;
  height: 200px;
}
.chart-axis {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  font-size: 0.75rem;
  text-align: right;
}
.chart-bars {
  display: grid;
  grid-template-columns: repeat(var(--days), minmax(0, 1fr));
  gap: clamp(2px, 0.6vw, 8px);
  border-bottom: 1px solid var(--site-border);
  background: repeating-linear-gradient(
    to top,
    transparent 0,
    transparent calc(50% - 1px),
    var(--site-border) calc(50% - 1px),
    var(--site-border) 50%
  );
}
.chart-day {
  display: flex;
  align-items: end;
  justify-content: center;
  height: 100%;
  min-width: 0;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  border-radius: 5px 5px 0 0;
}
.chart-bar {
  display: block;
  width: 100%;
  max-width: 46px;
  min-height: 3px;
  border-radius: 5px 5px 0 0;
  background: var(--site-accent);
  opacity: 0.6;
}
.chart-bar.is-zero {
  background: var(--site-border);
  opacity: 1;
}
.chart-day.is-selected {
  background: var(--site-hover);
}
.chart-day.is-selected .chart-bar {
  opacity: 1;
}
.chart-day:focus-visible {
  outline: 2px solid var(--site-accent);
  outline-offset: 3px;
}
.chart-dates {
  display: flex;
  justify-content: space-between;
  margin: 0.75rem 0 0 2.75rem;
  gap: 0.5rem;
}
@media (max-width: 480px) {
  .chart-plot {
    height: 160px;
  }
}
</style>
