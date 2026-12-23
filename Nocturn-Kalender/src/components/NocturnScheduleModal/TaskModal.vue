<!--
  - SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
  - SPDX-License-Identifier: AGPL-3.0-or-later
-->

<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import {
	NcButton,
	NcCheckboxRadioSwitch,
	NcDateTimePickerNative,
	NcModal,
	NcSelect,
	NcTextArea,
	NcTextField,
} from '@nextcloud/vue'
import { computed, ref } from 'vue'
import CheckIcon from 'vue-material-design-icons/Check.vue'
import DeleteIcon from 'vue-material-design-icons/Delete.vue'
import PlusIcon from 'vue-material-design-icons/Plus.vue'
import NocturnSubtask from '@/models/nocturnSubtask.js'
import NocturnTask from '@/models/nocturnTask.js'
import useNocturnScheduleStore from '@/store/nocturnSchedule.js'
import logger from '@/utils/logger.js'

const props = defineProps<{
	task: NocturnTask
	isNew: boolean
}>()

const emit = defineEmits<{
	close: []
}>()

const nocturnScheduleStore = useNocturnScheduleStore()

const isLoading = ref(false)
const editing = ref<NocturnTask>(props.task.clone())
// Edited as a local list, persisted (saveSubtask per row) only on "Save" -
// mirrors how `editing` itself is only pushed to the server on submit.
const subtasks = ref<NocturnSubtask[]>(
	props.isNew ? [] : nocturnScheduleStore.subtasksForTask(props.task.uid).map((subtask) => subtask.clone()),
)
const newSubtaskTitle = ref('')

const formTitle = props.isNew ? t('nocturnkalender', 'Create task') : t('nocturnkalender', 'Edit task')
const saveButtonText = props.isNew ? t('nocturnkalender', 'Create') : t('nocturnkalender', 'Save')

const priorityOptions = [
	{ value: 0, label: t('nocturnkalender', 'None') },
	{ value: 1, label: t('nocturnkalender', 'Low') },
	{ value: 2, label: t('nocturnkalender', 'Medium') },
	{ value: 3, label: t('nocturnkalender', 'High') },
]

const selectedPriority = computed<{ value: number, label: string }>({
	get: () => priorityOptions.find((option) => option.value === editing.value.priority) ?? priorityOptions[0],
	set: (option) => {
		editing.value.priority = option.value
	},
})

function addSubtask(): void {
	const title = newSubtaskTitle.value.trim()
	if (!title) {
		return
	}
	subtasks.value.push(new NocturnSubtask({ title, sortOrder: subtasks.value.length }))
	newSubtaskTitle.value = ''
}

function removeSubtask(index: number): void {
	subtasks.value.splice(index, 1)
}

/**
 * Days since 1970-01-01 UTC for the calendar date picked by the user,
 * matching Java's LocalDate.toEpochDay() (used by the NocTurn Android app).
 */
function toEpochDay(date: Date): number {
	const utcMidnight = Date.UTC(date.getFullYear(), date.getMonth(), date.getDate())
	return Math.floor(utcMidnight / 86400000)
}

const dueDate = computed<Date>({
	get: () => new Date(editing.value.dueEpochDay * 86400000),
	set: (date: Date) => {
		editing.value.dueEpochDay = toEpochDay(date)
	},
})

const dueTime = computed<Date>({
	get: () => editing.value.dueEpochMillis ? new Date(editing.value.dueEpochMillis) : new Date(new Date().setHours(9, 0, 0, 0)),
	set: (date: Date) => {
		editing.value.dueEpochMillis = date.getTime()
	},
})

async function save(): Promise<void> {
	if (editing.value.allDay) {
		editing.value.dueEpochMillis = null
	} else if (!editing.value.dueEpochMillis) {
		editing.value.dueEpochMillis = dueTime.value.getTime()
	}
	isLoading.value = true
	try {
		const saved = await nocturnScheduleStore.saveTask(editing.value)
		for (const [index, subtask] of subtasks.value.entries()) {
			subtask.taskUid = saved.uid
			subtask.sortOrder = index
			await nocturnScheduleStore.saveSubtask(subtask)
		}
		emit('close')
	} catch (error) {
		logger.error('Failed to save NocTurn task', { error })
	} finally {
		isLoading.value = false
	}
}
</script>

<template>
	<NcModal
		size="small"
		:name="formTitle"
		@close="$emit('close')">
		<div class="nocturn-task-modal">
			<h2>{{ formTitle }}</h2>

			<NcTextField
				v-model="editing.title"
				class="nocturn-task-modal__row"
				:label="t('nocturnkalender', 'Title')" />

			<NcTextArea
				v-model="editing.notes"
				class="nocturn-task-modal__row"
				:label="t('nocturnkalender', 'Details')" />

			<div class="nocturn-task-modal__row">
				<label>{{ t('nocturnkalender', 'Due date') }}</label>
				<NcDateTimePickerNative
					v-model="dueDate"
					:hideLabel="true"
					type="date" />
			</div>

			<NcCheckboxRadioSwitch
				v-model="editing.allDay"
				class="nocturn-task-modal__row"
				type="switch">
				{{ t('nocturnkalender', 'All day') }}
			</NcCheckboxRadioSwitch>

			<div v-if="!editing.allDay" class="nocturn-task-modal__row">
				<label>{{ t('nocturnkalender', 'Due time') }}</label>
				<NcDateTimePickerNative
					v-model="dueTime"
					:hideLabel="true"
					type="time" />
			</div>

			<div class="nocturn-task-modal__row">
				<label>{{ t('nocturnkalender', 'Priority') }}</label>
				<NcSelect
					v-model="selectedPriority"
					:options="priorityOptions"
					:clearable="false"
					label="label" />
			</div>

			<NcCheckboxRadioSwitch
				:modelValue="editing.recurrenceIntervalDays !== null"
				class="nocturn-task-modal__row"
				type="switch"
				@update:modelValue="(enabled) => { editing.recurrenceIntervalDays = enabled ? 1 : null }">
				{{ t('nocturnkalender', 'Repeats') }}
			</NcCheckboxRadioSwitch>

			<div v-if="editing.recurrenceIntervalDays !== null" class="nocturn-task-modal__row">
				<NcTextField
					v-model.number="editing.recurrenceIntervalDays"
					type="number"
					:min="1"
					:label="t('nocturnkalender', 'Every X days')" />
				<NcCheckboxRadioSwitch
					v-model="editing.recurrenceAfterCompletion"
					type="switch">
					{{ t('nocturnkalender', 'Count from completion date instead of due date') }}
				</NcCheckboxRadioSwitch>
			</div>

			<div class="nocturn-task-modal__row">
				<label>{{ t('nocturnkalender', 'Subtasks') }}</label>
				<ul class="nocturn-task-modal__subtasks">
					<li v-for="(subtask, index) in subtasks" :key="index" class="nocturn-task-modal__subtask-row">
						<NcCheckboxRadioSwitch v-model="subtask.completed" :aria-label="t('nocturnkalender', 'Done')" />
						<NcTextField v-model="subtask.title" class="nocturn-task-modal__subtask-title" :label="t('nocturnkalender', 'Subtask title')" :hideLabel="true" />
						<NcButton variant="tertiary" :aria-label="t('nocturnkalender', 'Remove subtask')" @click="removeSubtask(index)">
							<template #icon>
								<DeleteIcon :size="18" />
							</template>
						</NcButton>
					</li>
				</ul>
				<div class="nocturn-task-modal__subtask-row">
					<NcTextField
						v-model="newSubtaskTitle"
						class="nocturn-task-modal__subtask-title"
						:label="t('nocturnkalender', 'New subtask')"
						:hideLabel="true"
						@keyup.enter="addSubtask" />
					<NcButton variant="tertiary" :aria-label="t('nocturnkalender', 'Add subtask')" @click="addSubtask">
						<template #icon>
							<PlusIcon :size="18" />
						</template>
					</NcButton>
				</div>
			</div>

			<NcButton
				class="nocturn-task-modal__submit"
				variant="primary"
				:disabled="!editing.title || isLoading"
				@click="save">
				<template #icon>
					<CheckIcon :size="20" />
				</template>
				{{ saveButtonText }}
			</NcButton>
		</div>
	</NcModal>
</template>

<style lang="scss" scoped>
.nocturn-task-modal {
	padding: 12px 20px 20px;

	&__row {
		margin-bottom: 12px;
	}

	&__submit {
		margin-top: 8px;
	}

	&__subtasks {
		list-style: none;
		margin: 0;
		padding: 0;
	}

	&__subtask-row {
		display: flex;
		align-items: center;
		gap: 4px;
	}

	&__subtask-title {
		flex: 1;
	}
}
</style>
