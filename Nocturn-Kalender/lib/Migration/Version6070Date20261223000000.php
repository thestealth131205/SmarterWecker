<?php

declare(strict_types=1);

/**
 * SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

namespace OCA\NocturnKalender\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * Extends the NocTurn task sync (Phase D of the calendar expansion plan):
 * adds priority/list/recurrence columns to `calendar_noct_tasks` and two new
 * tables (`calendar_noct_subtasks`, `calendar_noct_task_reminders`) so the
 * richer Android task model (priority, lists, subtask checklists, multiple
 * reminders) syncs bidirectionally instead of only the original title/notes/
 * due-date/completed/color fields.
 *
 * `list_id` deliberately stays an opaque round-tripped value: NocTurn
 * Android's `TaskListEntity` has no `uid` of its own yet, so a list created
 * on one device cannot be matched to the "same" list on another device -
 * same documented limitation as `latestWakeupHour`/`linkedAlarmId` elsewhere
 * in this app. `linked_alarm_id` is intentionally NOT synced at all: alarms
 * are purely local/on-device data with no server-side representation.
 */
class Version6070Date20261223000000 extends SimpleMigrationStep {
	/**
	 * @param IOutput $output
	 * @param Closure $schemaClosure The `\Closure` returns a `ISchemaWrapper`
	 * @param array $options
	 * @return null|ISchemaWrapper
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if ($schema->hasTable('calendar_noct_tasks')) {
			$table = $schema->getTable('calendar_noct_tasks');
			if (!$table->hasColumn('priority')) {
				// 0 = none, 1 = low, 2 = medium, 3 = high (matches Android's TaskEntity.priority).
				// Needs an explicit DB default for the same reason as `weekday` in
				// Version6070Date20261023000000: 0 is both the PHP property default AND a
				// common real value, so Entity::setter() would drop it from the INSERT list.
				$table->addColumn('priority', Types::SMALLINT, [
					'notnull' => true,
					'default' => 0,
				]);
			}
			if (!$table->hasColumn('list_id')) {
				// Opaque, round-tripped only - see class doc comment above.
				$table->addColumn('list_id', Types::BIGINT, [
					'notnull' => false,
				]);
			}
			if (!$table->hasColumn('recurrence_interval_days')) {
				$table->addColumn('recurrence_interval_days', Types::INTEGER, [
					'notnull' => false,
				]);
			}
			if (!$table->hasColumn('recurrence_after_completion')) {
				$table->addColumn('recurrence_after_completion', Types::BOOLEAN, [
					'notnull' => true,
					'default' => false,
				]);
			}
		}

		if (!$schema->hasTable('calendar_noct_subtasks')) {
			$table = $schema->createTable('calendar_noct_subtasks');
			$table->addColumn('id', Types::BIGINT, [
				'autoincrement' => true,
				'notnull' => true,
				'length' => 11,
				'unsigned' => true,
			]);
			$table->addColumn('uid', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			$table->addColumn('user_id', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			// References calendar_noct_tasks.uid (not the numeric id), same
			// style as job_uid/shift_uid on calendar_noct_occurr.
			$table->addColumn('task_uid', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			$table->addColumn('title', Types::STRING, [
				'notnull' => true,
				'length' => 255,
			]);
			$table->addColumn('completed', Types::BOOLEAN, [
				'notnull' => true,
				'default' => false,
			]);
			$table->addColumn('sort_order', Types::INTEGER, [
				'notnull' => true,
				'default' => 0,
			]);
			$table->addColumn('created_at', Types::BIGINT, [
				'notnull' => true,
			]);
			$table->addColumn('updated_at', Types::BIGINT, [
				'notnull' => true,
			]);
			$table->addColumn('deleted_at', Types::BIGINT, [
				'notnull' => false,
			]);

			$table->setPrimaryKey(['id']);
			$table->addUniqueIndex(['user_id', 'uid'], 'noct_subtasks_user_uid_uniq');
			$table->addIndex(['user_id', 'task_uid'], 'noct_subtasks_user_task_idx');
			$table->addIndex(['user_id', 'updated_at'], 'noct_subtasks_user_updated_idx');
		}

		if (!$schema->hasTable('calendar_noct_task_reminders')) {
			$table = $schema->createTable('calendar_noct_task_reminders');
			$table->addColumn('id', Types::BIGINT, [
				'autoincrement' => true,
				'notnull' => true,
				'length' => 11,
				'unsigned' => true,
			]);
			$table->addColumn('uid', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			$table->addColumn('user_id', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			$table->addColumn('task_uid', Types::STRING, [
				'notnull' => true,
				'length' => 64,
			]);
			$table->addColumn('minutes_before', Types::INTEGER, [
				'notnull' => true,
			]);
			// 'notification' or 'email' (matches Android's TaskReminderEntity.channel).
			$table->addColumn('channel', Types::STRING, [
				'notnull' => true,
				'length' => 32,
				'default' => 'notification',
			]);
			$table->addColumn('email_address', Types::STRING, [
				'notnull' => false,
				'length' => 255,
			]);
			$table->addColumn('created_at', Types::BIGINT, [
				'notnull' => true,
			]);
			$table->addColumn('updated_at', Types::BIGINT, [
				'notnull' => true,
			]);
			$table->addColumn('deleted_at', Types::BIGINT, [
				'notnull' => false,
			]);

			$table->setPrimaryKey(['id']);
			$table->addUniqueIndex(['user_id', 'uid'], 'noct_task_rem_user_uid_uniq');
			$table->addIndex(['user_id', 'task_uid'], 'noct_task_rem_user_task_idx');
			$table->addIndex(['user_id', 'updated_at'], 'noct_task_rem_user_updated_idx');
		}

		return $schema;
	}
}
