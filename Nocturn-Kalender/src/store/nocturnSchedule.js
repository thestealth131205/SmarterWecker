/**
 * SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

import { defineStore } from 'pinia'
import NocturnJob from '@/models/nocturnJob.js'
import NocturnLesson from '@/models/nocturnLesson.js'
import NocturnRotation from '@/models/nocturnRotation.js'
import NocturnShift from '@/models/nocturnShift.js'
import NocturnSubtask from '@/models/nocturnSubtask.js'
import NocturnTask from '@/models/nocturnTask.js'
import NocturnTaskReminder from '@/models/nocturnTaskReminder.js'
import {
	applyRotation as applyRotationApi,
	deleteJob as deleteJobApi,
	deleteLesson as deleteLessonApi,
	deleteRotation as deleteRotationApi,
	deleteShift as deleteShiftApi,
	deleteSubtask as deleteSubtaskApi,
	deleteTask as deleteTaskApi,
	deleteTaskReminder as deleteTaskReminderApi,
	fetchChanges,
	fetchJobShares,
	fetchSharedWithMe,
	saveJob as saveJobApi,
	saveLesson as saveLessonApi,
	saveRotation as saveRotationApi,
	saveShift as saveShiftApi,
	saveSubtask as saveSubtaskApi,
	saveTask as saveTaskApi,
	saveTaskReminder as saveTaskReminderApi,
	shareJob as shareJobApi,
	unshareJob as unshareJobApi,
} from '@/services/nocturnScheduleService.js'
import logger from '@/utils/logger.js'

const HIDDEN_JOB_KEYS_STORAGE_KEY = 'nocturnkalender-hidden-job-keys'

/**
 * @return {string[]}
 */
function loadHiddenJobKeys() {
	try {
		const raw = localStorage.getItem(HIDDEN_JOB_KEYS_STORAGE_KEY)
		const parsed = raw ? JSON.parse(raw) : []
		return Array.isArray(parsed) ? parsed : []
	} catch {
		return []
	}
}

/**
 * Visibility key for one entry in the sidebar's job/share list - identifies
 * an owned job just by its uid, a shared-with-me job additionally by its
 * owner (two different owners could otherwise share a job uid).
 *
 * @param {string|null} ownerId null for the current user's own jobs
 * @param {string} jobUid
 * @return {string}
 */
export function nocturnJobVisibilityKey(ownerId, jobUid) {
	return ownerId ? `shared:${ownerId}:${jobUid}` : `own:${jobUid}`
}

export default defineStore('nocturnSchedule', {
	state: () => {
		return {
			jobs: {},
			shifts: {},
			// rotationUid -> NocturnRotation, days already merged in from rotationDays
			rotations: {},
			// lessonUid -> NocturnLesson (weekly timetable periods, student-mode jobs)
			lessons: {},
			// taskUid -> NocturnTask
			tasks: {},
			// subtaskUid -> NocturnSubtask
			subtasks: {},
			// reminderUid -> NocturnTaskReminder
			taskReminders: {},
			loaded: false,
			lastServerTime: 0,
			// Jobs other Nextcloud users shared with the current user:
			// [{ job: NocturnJob, ownerId, permission, shifts: NocturnShift[], rotations: NocturnRotation[] }]
			sharedWithMe: [],
			// Visibility keys (see nocturnJobVisibilityKey) of own/shared jobs
			// the user unchecked in the sidebar - hidden from the calendar grid.
			// Purely a client-side display preference, persisted in localStorage.
			hiddenJobKeys: loadHiddenJobKeys(),
		}
	},
	getters: {
		allJobs: (state) => Object.values(state.jobs).sort((a, b) => a.name.localeCompare(b.name)),
		shiftsForJob: (state) => (jobUid) => {
			return Object.values(state.shifts)
				.filter((shift) => shift.jobUid === jobUid)
				.sort((a, b) => (a.startHour * 60 + a.startMinute) - (b.startHour * 60 + b.startMinute))
		},
		rotationsForJob: (state) => (jobUid) => {
			return Object.values(state.rotations)
				.filter((rotation) => rotation.jobUid === jobUid)
				.sort((a, b) => a.name.localeCompare(b.name))
		},
		lessonsForJob: (state) => (jobUid) => {
			return Object.values(state.lessons)
				.filter((lesson) => lesson.jobUid === jobUid)
				.sort((a, b) => (a.weekday * 1440 + a.startHour * 60 + a.startMinute) - (b.weekday * 1440 + b.startHour * 60 + b.startMinute))
		},
		allTasks: (state) => {
			return Object.values(state.tasks)
				.sort((a, b) => (a.completed === b.completed ? a.dueEpochDay - b.dueEpochDay : a.completed ? 1 : -1))
		},
		subtasksForTask: (state) => (taskUid) => {
			return Object.values(state.subtasks)
				.filter((subtask) => subtask.taskUid === taskUid)
				.sort((a, b) => a.sortOrder - b.sortOrder)
		},
		/**
		 * @return {(taskUid: string) => {done: number, total: number}}
		 */
		subtaskProgressForTask(state) {
			return (taskUid) => {
				const items = Object.values(state.subtasks).filter((subtask) => subtask.taskUid === taskUid)
				return { done: items.filter((subtask) => subtask.completed).length, total: items.length }
			}
		},
		remindersForTask: (state) => (taskUid) => {
			return Object.values(state.taskReminders)
				.filter((reminder) => reminder.taskUid === taskUid)
				.sort((a, b) => a.minutesBefore - b.minutesBefore)
		},
		isJobVisible: (state) => (key) => !state.hiddenJobKeys.includes(key),
		/**
		 * Flattened list of own + shared-with-me jobs that are currently
		 * visible, in the shape the NocTurn FullCalendar event source needs.
		 */
		visibleScheduleEntries(state) {
			const entries = []
			for (const job of Object.values(state.jobs)) {
				const key = nocturnJobVisibilityKey(null, job.uid)
				if (state.hiddenJobKeys.includes(key)) {
					continue
				}
				entries.push({
					key,
					jobUid: job.uid,
					ownerId: null,
					job,
					shifts: this.shiftsForJob(job.uid),
					editable: true,
				})
			}
			for (const shared of state.sharedWithMe) {
				const key = nocturnJobVisibilityKey(shared.ownerId, shared.job.uid)
				if (state.hiddenJobKeys.includes(key)) {
					continue
				}
				entries.push({
					key,
					jobUid: shared.job.uid,
					ownerId: shared.ownerId,
					job: shared.job,
					shifts: shared.shifts,
					editable: shared.permission === 'WRITE',
				})
			}
			return entries
		},
	},
	actions: {
		/**
		 * Full initial sync. Safe to call multiple times - it just re-applies
		 * the delta since the last successful call.
		 */
		async loadAll() {
			try {
				const changes = await fetchChanges(this.lastServerTime)
				this.applyChanges(changes)
				this.loaded = true
			} catch (error) {
				logger.error('Failed to load NocTurn schedule', { error })
				throw error
			}
		},
		applyChanges(changes) {
			const rotationDaysByRotation = {}
			for (const day of changes.rotationDays ?? []) {
				if (!rotationDaysByRotation[day.rotationUid]) {
					rotationDaysByRotation[day.rotationUid] = []
				}
				rotationDaysByRotation[day.rotationUid].push(day)
			}

			for (const job of changes.jobs ?? []) {
				if (job.deletedAt) {
					delete this.jobs[job.uid]
				} else {
					this.jobs[job.uid] = new NocturnJob(job)
				}
			}

			for (const shift of changes.shifts ?? []) {
				if (shift.deletedAt) {
					delete this.shifts[shift.uid]
				} else {
					this.shifts[shift.uid] = new NocturnShift(shift)
				}
			}

			for (const rotation of changes.rotations ?? []) {
				if (rotation.deletedAt) {
					delete this.rotations[rotation.uid]
				} else {
					const days = (rotationDaysByRotation[rotation.uid] ?? [])
						.sort((a, b) => a.dayIndex - b.dayIndex)
						.map((day) => day.shiftUid)
					this.rotations[rotation.uid] = new NocturnRotation({ ...rotation, days })
				}
			}

			// Rotation day changes for rotations that weren't themselves part
			// of this delta (pattern edited, header untouched) still need to
			// update the already-loaded rotation's days.
			for (const [rotationUid, days] of Object.entries(rotationDaysByRotation)) {
				if (this.rotations[rotationUid] && !(changes.rotations ?? []).some((rotation) => rotation.uid === rotationUid)) {
					this.rotations[rotationUid].days = days
						.sort((a, b) => a.dayIndex - b.dayIndex)
						.map((day) => day.shiftUid)
				}
			}

			for (const lesson of changes.lessons ?? []) {
				if (lesson.deletedAt) {
					delete this.lessons[lesson.uid]
				} else {
					this.lessons[lesson.uid] = new NocturnLesson(lesson)
				}
			}

			for (const task of changes.tasks ?? []) {
				if (task.deletedAt) {
					delete this.tasks[task.uid]
				} else {
					this.tasks[task.uid] = new NocturnTask(task)
				}
			}

			for (const subtask of changes.subtasks ?? []) {
				if (subtask.deletedAt) {
					delete this.subtasks[subtask.uid]
				} else {
					this.subtasks[subtask.uid] = new NocturnSubtask(subtask)
				}
			}

			for (const reminder of changes.taskReminders ?? []) {
				if (reminder.deletedAt) {
					delete this.taskReminders[reminder.uid]
				} else {
					this.taskReminders[reminder.uid] = new NocturnTaskReminder(reminder)
				}
			}

			this.lastServerTime = changes.serverTime ?? this.lastServerTime
		},
		async saveJob(job) {
			try {
				const saved = await saveJobApi(job)
				this.jobs[saved.uid] = new NocturnJob(saved)
				return this.jobs[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn job', { error, job })
				throw error
			}
		},
		async deleteJob(uid) {
			try {
				await deleteJobApi(uid)
				delete this.jobs[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn job', { error, uid })
				throw error
			}
		},
		async saveShift(shift) {
			try {
				const saved = await saveShiftApi(shift)
				this.shifts[saved.uid] = new NocturnShift(saved)
				return this.shifts[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn shift', { error, shift })
				throw error
			}
		},
		async deleteShift(uid) {
			try {
				await deleteShiftApi(uid)
				delete this.shifts[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn shift', { error, uid })
				throw error
			}
		},
		async saveLesson(lesson) {
			try {
				const saved = await saveLessonApi(lesson)
				this.lessons[saved.uid] = new NocturnLesson(saved)
				return this.lessons[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn lesson', { error, lesson })
				throw error
			}
		},
		async deleteLesson(uid) {
			try {
				await deleteLessonApi(uid)
				delete this.lessons[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn lesson', { error, uid })
				throw error
			}
		},
		async saveTask(task) {
			try {
				const saved = await saveTaskApi(task)
				this.tasks[saved.uid] = new NocturnTask(saved)
				return this.tasks[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn task', { error, task })
				throw error
			}
		},
		async deleteTask(uid) {
			try {
				await deleteTaskApi(uid)
				delete this.tasks[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn task', { error, uid })
				throw error
			}
		},
		/**
		 * Toggles a task's completed flag - a dedicated action instead of
		 * making callers clone+saveTask themselves for this very common case.
		 *
		 * @param {import('@/models/nocturnTask.js').default} task
		 */
		async toggleTaskCompleted(task) {
			const updated = task.clone()
			updated.completed = !task.completed
			await this.saveTask(updated)
		},
		async saveSubtask(subtask) {
			try {
				const saved = await saveSubtaskApi(subtask)
				this.subtasks[saved.uid] = new NocturnSubtask(saved)
				return this.subtasks[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn subtask', { error, subtask })
				throw error
			}
		},
		async deleteSubtask(uid) {
			try {
				await deleteSubtaskApi(uid)
				delete this.subtasks[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn subtask', { error, uid })
				throw error
			}
		},
		async saveTaskReminder(reminder) {
			try {
				const saved = await saveTaskReminderApi(reminder)
				this.taskReminders[saved.uid] = new NocturnTaskReminder(saved)
				return this.taskReminders[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn task reminder', { error, reminder })
				throw error
			}
		},
		async deleteTaskReminder(uid) {
			try {
				await deleteTaskReminderApi(uid)
				delete this.taskReminders[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn task reminder', { error, uid })
				throw error
			}
		},
		async saveRotation(rotation) {
			try {
				const saved = await saveRotationApi(rotation)
				this.rotations[saved.uid] = new NocturnRotation({ ...saved, days: rotation.days })
				return this.rotations[saved.uid]
			} catch (error) {
				logger.error('Failed to save NocTurn rotation', { error, rotation })
				throw error
			}
		},
		async deleteRotation(uid) {
			try {
				await deleteRotationApi(uid)
				delete this.rotations[uid]
			} catch (error) {
				logger.error('Failed to delete NocTurn rotation', { error, uid })
				throw error
			}
		},
		/**
		 * @param {string} uid Rotation uid
		 * @param {number} startEpochDay Days since 1970-01-01 UTC
		 * @param {number} months How many months forward to generate
		 * @return {Promise<object>} `{fromEpochDay, toEpochDayExclusive, generatedDays}`
		 */
		async applyRotation(uid, startEpochDay, months) {
			try {
				return await applyRotationApi(uid, startEpochDay, months)
			} catch (error) {
				logger.error('Failed to apply NocTurn rotation', { error, uid })
				throw error
			}
		},
		/**
		 * @param {string} jobUid
		 * @param {string} sharedWithUserId
		 * @param {string} permission 'READ' or 'WRITE'
		 * @return {Promise<object>} Saved share as returned by the server
		 */
		async shareJob(jobUid, sharedWithUserId, permission) {
			try {
				return await shareJobApi(jobUid, sharedWithUserId, permission)
			} catch (error) {
				logger.error('Failed to share NocTurn job', { error, jobUid, sharedWithUserId })
				throw error
			}
		},
		/**
		 * @param {string} jobUid
		 * @param {string} sharedWithUserId
		 * @return {Promise<void>}
		 */
		async unshareJob(jobUid, sharedWithUserId) {
			try {
				await unshareJobApi(jobUid, sharedWithUserId)
			} catch (error) {
				logger.error('Failed to unshare NocTurn job', { error, jobUid, sharedWithUserId })
				throw error
			}
		},
		/**
		 * @param {string} jobUid
		 * @return {Promise<object[]>}
		 */
		async loadSharesForJob(jobUid) {
			try {
				return await fetchJobShares(jobUid)
			} catch (error) {
				logger.error('Failed to load NocTurn job shares', { error, jobUid })
				throw error
			}
		},
		/**
		 * Loads every job other Nextcloud users shared with the current
		 * user, into `sharedWithMe`.
		 */
		/**
		 * Shows/hides one own or shared job in the calendar grid - see
		 * {@see nocturnJobVisibilityKey}. Purely local to this browser, not
		 * synced to the server or the NocTurn Android app.
		 *
		 * @param {string} key
		 */
		toggleJobVisibility(key) {
			if (this.hiddenJobKeys.includes(key)) {
				this.hiddenJobKeys = this.hiddenJobKeys.filter((existing) => existing !== key)
			} else {
				this.hiddenJobKeys = [...this.hiddenJobKeys, key]
			}
			try {
				localStorage.setItem(HIDDEN_JOB_KEYS_STORAGE_KEY, JSON.stringify(this.hiddenJobKeys))
			} catch (error) {
				logger.error('Failed to persist NocTurn job visibility', { error })
			}
		},
		async loadSharedWithMe() {
			try {
				const entries = await fetchSharedWithMe()
				this.sharedWithMe = entries.map((entry) => ({
					job: new NocturnJob(entry.job),
					ownerId: entry.ownerId,
					permission: entry.permission,
					shifts: (entry.shifts ?? []).map((shift) => new NocturnShift(shift)),
					rotations: (entry.rotations ?? []).map((rotation) => new NocturnRotation(rotation)),
				}))
			} catch (error) {
				logger.error('Failed to load jobs shared with the current user', { error })
				throw error
			}
		},
	},
})
