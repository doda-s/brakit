-- Match rules configured per tournament (RF02.4); the defaults follow robot hockey and fill existing rows
alter table tournament
    add column format                 varchar(32) not null default 'SINGLE_ELIMINATION'
        check (format in ('SINGLE_ELIMINATION')),
    add column points_per_win         integer     not null default 3 check (points_per_win > 0),
    add column forfeit_winner_score   integer     not null default 3,
    add column forfeit_loser_score    integer     not null default 0,
    add column tiebreak_mode          varchar(16) not null default 'AUTOMATIC'
        check (tiebreak_mode in ('AUTOMATIC', 'MANUAL')),
    add column match_duration_seconds integer     not null default 300 check (match_duration_seconds > 0),
    add column status                 varchar(16) not null default 'SCHEDULED'
        check (status in ('SCHEDULED', 'IN_PROGRESS', 'FINISHED')),
    -- The forfeit score must favor the winner
    add constraint tournament_forfeit_score_check
        check (forfeit_loser_score >= 0 and forfeit_winner_score > forfeit_loser_score);

-- A tournament needs at least 2 teams (RN01); a limit of 1 allows at most 1 team, so raising it breaks nothing
update tournament set team_count_limit = 2 where team_count_limit = 1;

alter table tournament drop constraint tournament_team_count_limit_check;
alter table tournament add constraint tournament_team_count_limit_check check (team_count_limit >= 2);
